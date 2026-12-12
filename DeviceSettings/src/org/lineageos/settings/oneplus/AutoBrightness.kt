/*
 * SPDX-FileCopyrightText: 2026 The PenguinOS Project
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.oneplus

import android.content.Context
import android.hardware.display.BrightnessConfiguration
import android.hardware.display.DisplayManager
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.Display
import com.android.settingslib.display.BrightnessUtils
import kotlin.math.log10

/** Manages the user auto-brightness curve and short-term model timeout. */
internal object AutoBrightness {
    private const val TAG = "OnePlusAutoBrightness"
    private const val PREFS_NAME = "auto_brightness"
    private const val KEY_DARK = "ab_curve_dark"
    private const val KEY_INDOOR = "ab_curve_indoor"
    private const val KEY_OUTDOOR = "ab_curve_outdoor"
    private const val KEY_MEMORY = "ab_memory_minutes"

    private const val DESCRIPTION = "oneplus_parts"

    // displayconfig.xml maps the minimum usable backlight (32) to 2.016 nits.
    private const val MIN_PANEL_NITS = 2.016f
    private const val DARK_LUX = 5f
    private const val MAX_DARK_BOOST_NITS = 12f

    val CURVE_RANGE = 40..200
    val MEMORY_RANGE = 1..60
    const val STOCK_MEMORY_MINUTES = 5

    /** Adjustment for each ambient light range, with 100 selecting the stock target. */
    data class Curve(val dark: Int = 100, val indoor: Int = 100, val outdoor: Int = 100) {
        val isDefault: Boolean
            get() = dark == 100 && indoor == 100 && outdoor == 100
    }

    enum class CurvePreset(val curve: Curve) {
        DIMMER(Curve(70, 80, 90)),
        STOCK(Curve()),
        BRIGHTER(Curve(130, 120, 110)),
    }

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = Settings.System.getInt(
        context.contentResolver,
        Settings.System.SCREEN_BRIGHTNESS_MODE,
        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
    ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC

    fun setEnabled(context: Context, enabled: Boolean): Boolean = Settings.System.putInt(
        context.contentResolver,
        Settings.System.SCREEN_BRIGHTNESS_MODE,
        if (enabled) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
    )

    fun currentLevel(context: Context): Float? = runCatching {
        val dm = context.getSystemService(DisplayManager::class.java) ?: return null
        val info = dm.getDisplay(Display.DEFAULT_DISPLAY)?.brightnessInfo
        val (value, min, max) = if (
            info != null &&
            info.brightness.isFinite() && info.brightness >= 0f &&
            info.brightnessMinimum.isFinite() && info.brightnessMaximum.isFinite() &&
            info.brightnessMaximum > info.brightnessMinimum
        ) {
            Triple(info.brightness, info.brightnessMinimum, info.brightnessMaximum)
        } else {
            val raw = dm.getBrightness(Display.DEFAULT_DISPLAY)
                .takeIf { it.isFinite() && it >= 0f }
                ?: return null
            Triple(raw, 0f, 1f)
        }
        // Match Display settings and SystemUI by honoring sys.brightness.disable_gamma_conversion.
        val gamma = BrightnessUtils.convertLinearToGammaFloat(value.coerceIn(min, max), min, max)
        ((gamma - BrightnessUtils.GAMMA_SPACE_MIN).toFloat() /
            (BrightnessUtils.GAMMA_SPACE_MAX - BrightnessUtils.GAMMA_SPACE_MIN)).coerceIn(0f, 1f)
    }.getOrNull()

    fun curve(context: Context): Curve = prefs(context).run {
        Curve(
            getInt(KEY_DARK, 100).coerceIn(CURVE_RANGE),
            getInt(KEY_INDOOR, 100).coerceIn(CURVE_RANGE),
            getInt(KEY_OUTDOOR, 100).coerceIn(CURVE_RANGE),
        )
    }

    /** Older versions stored zero for the system default. */
    fun memoryMinutes(context: Context): Int =
        prefs(context).getInt(KEY_MEMORY, STOCK_MEMORY_MINUTES)
            .takeIf { it in MEMORY_RANGE } ?: STOCK_MEMORY_MINUTES

    fun setCurve(context: Context, curve: Curve): Boolean {
        val clamped = Curve(
            curve.dark.coerceIn(CURVE_RANGE),
            curve.indoor.coerceIn(CURVE_RANGE),
            curve.outdoor.coerceIn(CURVE_RANGE),
        )
        if (!applyCurve(context, clamped, memoryMinutes(context))) return false
        prefs(context).edit()
            .putInt(KEY_DARK, clamped.dark)
            .putInt(KEY_INDOOR, clamped.indoor)
            .putInt(KEY_OUTDOOR, clamped.outdoor)
            .apply()
        return true
    }

    fun setMemoryMinutes(context: Context, minutes: Int): Boolean {
        val clamped = minutes.coerceIn(MEMORY_RANGE)
        if (!applyCurve(context, curve(context), clamped)) return false
        prefs(context).edit().putInt(KEY_MEMORY, clamped).apply()
        return true
    }

    /** Stock curve as (lux[], nits[]). */
    fun defaultCurve(context: Context): Pair<FloatArray, FloatArray>? = runCatching {
        context.getSystemService(DisplayManager::class.java)
            ?.defaultBrightnessConfiguration?.curve?.let { it.first to it.second }
    }.onFailure { Log.w(TAG, "No default brightness curve", it) }.getOrNull()

    /** Stock curve scaled per ambient range and kept monotonically non-decreasing. */
    fun scaledCurve(base: Pair<FloatArray, FloatArray>, curve: Curve): Pair<FloatArray, FloatArray> {
        val (lux, nits) = base
        // The last Expressiveness target is the panel peak.
        val peak = nits.last()
        val out = FloatArray(nits.size)
        // Doubling the stock 0 lux target only gives 5 nits. Weight the extra
        // lift toward the top of the slider and fade it out by 5 lux.
        val aboveStock = (curve.dark - 100).coerceAtLeast(0) / 100f
        val darkBoost = MAX_DARK_BOOST_NITS * aboveStock * aboveStock
        var floor = MIN_PANEL_NITS
        for (i in nits.indices) {
            val target = nits[i] * (percentAt(lux[i], curve) / 100f)
            val boost = darkBoost * (1f - lux[i] / DARK_LUX).coerceAtLeast(0f)
            out[i] = (target + boost).coerceIn(floor, peak)
            floor = out[i]
        }
        return lux.copyOf() to out
    }

    /** Blend neighboring slider percentages on a logarithmic lux scale. */
    private fun percentAt(lux: Float, c: Curve): Float {
        fun blend(from: Int, to: Int, start: Float, end: Float): Float {
            val t = log10(lux / start) / log10(end / start)
            return from + (to - from) * t
        }

        return when {
            lux <= DARK_LUX -> c.dark.toFloat()
            lux < 50f -> blend(c.dark, c.indoor, DARK_LUX, 50f)
            lux <= 300f -> c.indoor.toFloat()
            lux < 3000f -> blend(c.indoor, c.outdoor, 300f, 3000f)
            else -> c.outdoor.toFloat()
        }
    }

    /** Hands the curve to DisplayManager; stock curve and default timeout clear custom config. */
    fun applyCurve(context: Context, curve: Curve, memoryMinutes: Int, tag: String = ""): Boolean {
        val dm = context.getSystemService(DisplayManager::class.java) ?: return false
        return runCatching {
            if (curve.isDefault && memoryMinutes == STOCK_MEMORY_MINUTES && tag.isEmpty()) {
                dm.setBrightnessConfiguration(null)
                return true
            }
            val base = defaultCurve(context) ?: return false
            val (lux, nits) = scaledCurve(base, curve)
            val builder = BrightnessConfiguration.Builder(lux, nits)
                .setDescription("$DESCRIPTION$tag")
            if (memoryMinutes != STOCK_MEMORY_MINUTES) {
                builder.setShortTermModelTimeoutMillis(memoryMinutes * 60_000L)
            }
            dm.setBrightnessConfiguration(builder.build())
            true
        }.onFailure { Log.e(TAG, "Cannot set brightness configuration", it) }.getOrDefault(false)
    }

    @JvmStatic
    fun restore(context: Context) {
        val curve = curve(context)
        val memory = memoryMinutes(context)
        if (!curve.isDefault || memory != STOCK_MEMORY_MINUTES) {
            applyCurve(context, curve, memory)
        } else {
            // Forgetting adjustments on stock can leave a tagged copy of a pre-OTA curve.
            val dm = context.getSystemService(DisplayManager::class.java) ?: return
            runCatching {
                if (dm.brightnessConfiguration?.description?.startsWith(DESCRIPTION) == true) {
                    dm.setBrightnessConfiguration(null)
                }
            }.onFailure { Log.w(TAG, "Cannot restore the default brightness curve", it) }
        }
    }

    /** Clears learned slider offsets and resets the short-term model. */
    fun forgetAdjustments(context: Context): Boolean {
        val cleared = Settings.System.putFloatForUser(
            context.contentResolver,
            Settings.System.SCREEN_AUTO_BRIGHTNESS_ADJ,
            0f,
            UserHandle.USER_CURRENT,
        )
        val applied = applyCurve(
            context,
            curve(context),
            memoryMinutes(context),
            System.currentTimeMillis().toString(),
        )
        return cleared && applied
    }

    /** Restores stock curve and learning timeout. */
    fun resetAll(context: Context): Boolean {
        if (!applyCurve(context, Curve(), STOCK_MEMORY_MINUTES)) return false
        prefs(context).edit()
            .remove(KEY_DARK)
            .remove(KEY_INDOOR)
            .remove(KEY_OUTDOOR)
            .remove(KEY_MEMORY)
            .apply()
        return true
    }
}
