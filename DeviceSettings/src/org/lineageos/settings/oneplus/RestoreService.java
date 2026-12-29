/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.util.Log;

public class RestoreService extends Service {
    private static final int MAX_ATTEMPTS = 5;
    private static final long RETRY_DELAY_MS = 500;
    private static final long KERNEL_TIMEOUT_MS = 30_000;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private int mAttempts;
    private long mKernelDeadline;
    private boolean mDisplayPending;
    private boolean mKernelPending;

    private final BroadcastReceiver mScreenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // The panel may still be powering on when SCREEN_ON arrives.
            scheduleRestore();
        }
    };

    private final Runnable mRestore = this::restore;

    private void restore() {
        if (DcDimming.restore(this)) {
            mDisplayPending = false;
            finishIfIdle();
        } else if (++mAttempts < MAX_ATTEMPTS) {
            mHandler.postDelayed(mRestore, RETRY_DELAY_MS);
        }
        // If the display is off, wait for SCREEN_ON before trying again.
    }

    private void scheduleRestore() {
        mDisplayPending = true;
        mHandler.removeCallbacks(mRestore);
        mAttempts = 0;
        mHandler.postDelayed(mRestore, RETRY_DELAY_MS);
    }

    private void finishIfIdle() {
        if (!mDisplayPending && !mKernelPending) {
            stopSelf();
        }
    }

    private final Runnable mRestoreKernel = this::restoreKernel;

    private void restoreKernel() {
        if (KernelTuning.isReady()) {
            KernelTuning.WORKER.execute(() -> {
                try {
                    KernelTuning.prepare(this);
                    DeviceExtras.restoreOtg(this);
                    DeviceExtrasService.refresh(this);
                } finally {
                    mHandler.post(() -> {
                        mKernelPending = false;
                        finishIfIdle();
                    });
                }
            });
        } else if (SystemClock.elapsedRealtime() < mKernelDeadline) {
            mHandler.postDelayed(mRestoreKernel, RETRY_DELAY_MS);
        } else {
            Log.w("OnePlusParts", "Kernel tuning setup did not finish during boot");
            mKernelPending = false;
            finishIfIdle();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        registerReceiver(mScreenReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON),
                Context.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        KernelTuning.WORKER.execute(() -> {
            Saturation.restore(this);
            PulseBrightness.capSavedLevel(getContentResolver());
            AutoBrightness.restore(this);
            Ltpo.restore(this);
        });
        if (!mKernelPending && (intent == null
                ? SystemProperties.getBoolean("sys.boot_completed", false)
                : Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()))) {
            KernelTuning.WORKER.execute(() -> GameModePresets.restoreGameSpacePresets(this));
            mKernelPending = true;
            mKernelDeadline = SystemClock.elapsedRealtime() + KERNEL_TIMEOUT_MS;
            restoreKernel();
        }
        scheduleRestore();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        mHandler.removeCallbacksAndMessages(null);
        unregisterReceiver(mScreenReceiver);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
