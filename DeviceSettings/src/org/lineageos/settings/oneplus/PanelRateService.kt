// SPDX-License-Identifier: Apache-2.0
package org.lineageos.settings.oneplus

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.hardware.HardwareBuffer
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import android.util.LruCache
import android.view.Display
import android.view.Gravity
import android.view.Surface
import android.view.SurfaceControl
import android.view.View
import android.view.ViewRootImpl
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import java.io.FileDescriptor
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

private const val TAG = "PanelRate"

// Ignore short bursts caused by posting a new number to an idle panel.
internal class PanelCadence {
    private var rate: Int? = null
    private var lastRedraw = 0L
    var oneHzPeriodStart = 0L
        private set

    fun onRedraw(now: Long) {
        lastRedraw = now
    }

    private fun commit(measured: Int, newest: Long): Int? {
        val previous = rate
        // Cover the encoder's 192 ms grace period plus composition latency.
        // Keep accepting real mode changes during continuous scrolling.
        if (previous != null && previous <= 30 && measured > previous &&
            lastRedraw != 0L && newest - lastRedraw < 300_000_000L) {
            return previous
        }
        // Avoid redrawing for one-Hz rounding jitter at high rates.
        if (previous == null || previous < 30 || abs(measured - previous) > 1) {
            rate = measured
        }
        return rate
    }

    private fun medianActivePeriod(edges: LongArray): Long {
        val a = edges[0] - edges[1]
        val b = if (edges[2] != 0L) edges[1] - edges[2] else a
        val c = if (edges[3] != 0L) edges[2] - edges[3] else b
        if (b !in 4_000_000L until 45_000_000L || c !in 4_000_000L until 45_000_000L) return a
        return maxOf(minOf(a, b), minOf(maxOf(a, b), c))
    }

    fun sample(edges: LongArray, now: Long): Int? {
        oneHzPeriodStart = 0L
        val newest = edges[0]
        if (newest == 0L || now - newest > 2_500_000_000L) {
            rate = null
            return null
        }
        val period = newest - edges[1]
        if (edges[1] == 0L || period !in 4_000_000L..1_250_000_000L) {
            return rate
        }

        // Complete 1 Hz period outlasts AA577's step-down sequence.
        if (period >= 850_000_000L) {
            oneHzPeriodStart = edges[1]
            return commit(1, newest)
        }
        if (period >= 45_000_000L) {
            return sampleLow(edges, newest, period)
        }
        return sampleActive(edges, newest)
    }

    // AA577 steps through one ~50 ms, two ~100 ms, and three ~200 ms intervals
    // on its way to 1 Hz; require >= 4 matching steps (and >= 700 ms at >= 150 ms).
    private fun sampleLow(edges: LongArray, newest: Long, period: Long): Int? {
        val tolerance = maxOf(4_000_000L, period / 7)
        var count = 0
        for (i in 1 until edges.size) {
            if (edges[i] == 0L) break
            val interval = edges[i - 1] - edges[i]
            if (interval !in 45_000_000L..300_000_000L || abs(interval - period) > tolerance) {
                break
            }
            count = i
        }
        val span = if (count > 0) newest - edges[count] else 0L
        if (count >= 4 && (period < 150_000_000L || span >= 700_000_000L)) {
            return commit((1_000_000_000.0 * count / span).roundToInt(), newest)
        }
        return rate
    }

    // Active cadence (< 45 ms): allow minor GPIO IRQ jitter around the active period,
    // suppress short SF idle-switch bursts while at idle, and catch oscillating patterns.
    private fun sampleActive(edges: LongArray, newest: Long): Int? {
        val ref = medianActivePeriod(edges)
        val tolerance = maxOf(1_800_000L, ref / 8)
        var strictCount = 0
        for (i in 1 until edges.size) {
            if (edges[i] == 0L) break
            val interval = edges[i - 1] - edges[i]
            if (interval !in 4_000_000L until 45_000_000L || abs(interval - ref) > tolerance) {
                break
            }
            strictCount = i
        }
        if (strictCount >= 2) {
            val span = newest - edges[strictCount]
            if (span >= 50_000_000L) {
                val measured = (1_000_000_000.0 * strictCount / span).roundToInt()
                val previous = rate
                if (previous != null && previous <= 10 && measured < 50 && span < 180_000_000L) {
                    return previous
                }
                return commit(measured, newest)
            }
        }

        // Require multiple back-and-forth transitions so clean step changes wait one frame.
        var mixCount = 0
        var jumps = 0
        var lastInterval = 0L
        for (i in 1 until edges.size) {
            if (edges[i] == 0L) break
            val interval = edges[i - 1] - edges[i]
            if (interval !in 4_000_000L until 45_000_000L) break
            if (lastInterval != 0L && abs(interval - lastInterval) > maxOf(2_500_000L, minOf(interval, lastInterval) / 6)) {
                jumps++
            }
            lastInterval = interval
            mixCount = i
            if (newest - edges[i] >= 250_000_000L && i >= 4) break
        }
        if (mixCount >= 4 && jumps >= 2) {
            val span = newest - edges[mixCount]
            if (span >= 180_000_000L) {
                return commit((1_000_000_000.0 * mixCount / span).roundToInt(), newest)
            }
        }
        return rate
    }
}

class PanelRateService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val windows by lazy { getSystemService(WindowManager::class.java)!! }
    private var label: PanelLabel? = null
    private var fd: FileDescriptor? = null
    private val bytes = ByteArray(32 * Long.SIZE_BYTES)
    private val timestamps = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).asLongBuffer()
    private val edges = LongArray(32)
    private var cadence = PanelCadence()
    private var displayState = Display.STATE_UNKNOWN
    private var dozeStart = 0L
    private var dozeWakeLock: PowerManager.WakeLock? = null
    private var lastPulse = 0L
    private var lastProgress = 0L
    private val poll = Runnable { update() }

    private val displays by lazy { getSystemService(DisplayManager::class.java)!! }
    private val screen = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = onDisplayChanged(id)
        override fun onDisplayRemoved(id: Int) = onDisplayChanged(id)
        override fun onDisplayChanged(id: Int) {
            if (id == Display.DEFAULT_DISPLAY) syncScreen()
        }
    }

    override fun onCreate() {
        super.onCreate()
        displays.registerDisplayListener(screen, handler)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Ltpo.indicatorEnabled(this)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        syncScreen()
        return START_STICKY
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    // The window handles placement and rotation. Only the child buffer changes
    // while sampling, so updating the digits never schedules a View traversal.
    private inner class PanelLabel : View(this@PanelRateService),
        ViewRootImpl.SurfaceChangedCallback {
        private val layer = SurfaceControl.Builder().setName("Panel cadence").build()
        private val buffers = object : LruCache<String, HardwareBuffer>(12) {
            override fun create(key: String) = render(key)

            override fun entryRemoved(evicted: Boolean, key: String, oldValue: HardwareBuffer,
                newValue: HardwareBuffer?) {
                oldValue.close()
            }
        }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = dp(14).toFloat()
            textAlign = Paint.Align.CENTER
        }
        private var dozing = false
        private var value = "—"
        private var attached = false

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewRootImpl.addSurfaceChangedCallback(this)
        }

        override fun surfaceCreated(t: SurfaceControl.Transaction) {
            attached = false
            invalidate()
        }

        override fun surfaceReplaced(t: SurfaceControl.Transaction) {
            attached = false
            invalidate()
        }

        override fun surfaceDestroyed() {
            attached = false
        }

        override fun onDraw(canvas: Canvas) {
            if (attached) return
            val transaction = rootSurfaceControl?.buildReparentTransaction(layer)
            if (transaction == null) {
                post { if (!attached && isAttachedToWindow) invalidate() }
                return
            }
            transaction.use {
                it.setLayer(layer, 1).show(layer)
                drawValue(it)
            }
            attached = true
        }

        fun setDozing(enabled: Boolean) {
            if (dozing == enabled) return
            dozing = enabled
            buffers.evictAll()
            redraw()
        }

        fun showRate(rate: Int?) {
            val next = rate?.toString() ?: "—"
            if (next == value) return
            value = next
            redraw()
        }

        private fun redraw() {
            if (attached) {
                SurfaceControl.Transaction().use { drawValue(it) }
            } else if (isAttachedToWindow) {
                invalidate()
            }
        }

        private fun drawValue(transaction: SurfaceControl.Transaction) {
            val buffer = buffers.get(value) ?: return
            // SurfaceFlinger checks isFrameActive() on each transaction. A
            // buffer-only update would reset its idle timer even for this layer.
            transaction.setFrameRate(layer, 0f, Surface.FRAME_RATE_COMPATIBILITY_NO_VOTE)
                .setBuffer(layer, buffer)
                .apply()
            cadence.onRedraw(System.nanoTime())
        }

        private fun render(text: String): HardwareBuffer? {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val radius = dp(8).toFloat()
            paint.color = Color.argb(0.35f, 0f, 0f, 0f)
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
            paint.color = Color.argb(if (dozing) 0.35f else 0.78f, 1f, 1f, 1f)
            canvas.drawText(getString(R.string.panel_rate_value, text), width / 2f,
                (height - paint.ascent() - paint.descent()) / 2f, paint)
            val hardwareBitmap = bitmap.copy(Bitmap.Config.HARDWARE, false)
            bitmap.recycle()
            return hardwareBitmap?.hardwareBuffer
        }

        override fun onDetachedFromWindow() {
            viewRootImpl.removeSurfaceChangedCallback(this)
            buffers.evictAll()
            SurfaceControl.Transaction().use { it.remove(layer).apply() }
            super.onDetachedFromWindow()
        }
    }

    private fun finishDozeSampling() {
        dozeWakeLock?.release()
        dozeWakeLock = null
    }

    private fun syncScreen() {
        val state = displays.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_OFF
        val dozing = Display.isDozeState(state)
        if (state == displayState && label != null) return
        // Handler polls pause in suspend. Cover the panel's step-down and one
        // full TE period once per AOD entry, even if it changes doze states.
        if (dozing && !Display.isDozeState(displayState)) {
            dozeStart = System.nanoTime()
            dozeWakeLock = getSystemService(PowerManager::class.java)!!
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OnePlusParts:PanelRate")
                .apply { acquire(3_000L) }
        } else if (!dozing) {
            finishDozeSampling()
        }
        displayState = state
        handler.removeCallbacks(poll)
        if (state == Display.STATE_OFF || state == Display.STATE_UNKNOWN) {
            // Keep the window for wake, but release the IRQ while fully off.
            closeReader()
            return
        }

        // Keep a single window above the shade throughout keyguard and AOD.
        // Reopening the last TE reader clears the driver's timestamp history.
        label?.let { view ->
            view.setDozing(dozing)
            update()
            return
        }
        val view = PanelLabel().apply { setDozing(dozing) }
        val params = LayoutParams(dp(76), dp(26), LayoutParams.TYPE_DISPLAY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.RIGHT
            x = dp(12)
            y = dp(48)
            title = "OnePlus panel refresh rate"
        }
        try {
            windows.addView(view, params)
        } catch (e: WindowManager.BadTokenException) {
            Log.w("OnePlusParts", "Cannot attach panel indicator", e)
            stopSelf()
            return
        }
        label = view
        update()
    }

    private fun readRate(view: PanelLabel) {
        try {
            val reader = fd ?: Os.open("/dev/aa577_te",
                OsConstants.O_RDONLY or OsConstants.O_CLOEXEC or OsConstants.O_NONBLOCK, 0)
                .also {
                    fd = it
                    lastProgress = System.nanoTime()
                    lastPulse = 0L
                }
            val size = Os.read(reader, bytes, 0, bytes.size)
            val now = System.nanoTime()
            if (size == bytes.size) {
                timestamps.rewind()
                timestamps.get(edges)
                if (edges[0] == lastPulse && now - lastProgress < 2_500_000_000L) return
                if (edges[0] != lastPulse) {
                    lastPulse = edges[0]
                    lastProgress = now
                }
                if (Log.isLoggable(TAG, Log.VERBOSE)) {
                    Log.v(TAG, "now=$now newest=$lastPulse periodsNs=" +
                        (1..5).joinToString { (edges[it - 1] - edges[it]).toString() })
                }
                val rate = cadence.sample(edges, now)
                if (rate != null) {
                    view.showRate(rate)
                    // The filter may retain a pre-lock 1 Hz reading during a burst.
                    if (dozeWakeLock != null && cadence.oneHzPeriodStart >= dozeStart) {
                        finishDozeSampling()
                    }
                } else if (edges[0] == 0L || now - edges[0] > 2_500_000_000L) {
                    view.showRate(null)
                }
                if (now - lastProgress < 3_000_000_000L) return
                Log.w(TAG, "No panel pulses for 3s, reconnecting")
            } else {
                Log.w(TAG, "Short panel read: $size")
            }
        } catch (e: ErrnoException) {
            Log.w(TAG, "Panel reader unavailable: ${e.message}")
        } catch (_: InterruptedIOException) {
            return
        }
        closeReader()
        view.showRate(null)
    }

    private fun update() {
        val view = label ?: return
        readRate(view)
        handler.postDelayed(poll, when {
            fd == null -> 500L
            Display.isDozeState(displayState) -> 200L
            else -> 50L
        })
    }

    private fun closeReader() {
        finishDozeSampling()
        fd?.let { runCatching { Os.close(it) } }
        fd = null
        cadence = PanelCadence()
    }

    private fun hide() {
        handler.removeCallbacks(poll)
        closeReader()
        label?.let { windows.removeViewImmediate(it) }
        label = null
    }

    override fun onDestroy() {
        displays.unregisterDisplayListener(screen)
        hide()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}
