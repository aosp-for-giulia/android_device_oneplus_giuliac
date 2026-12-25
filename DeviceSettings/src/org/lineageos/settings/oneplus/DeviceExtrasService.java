/*
 * SPDX-FileCopyrightText: 2024-2026 Lunaris AOSP
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.oneplus;

import android.app.ActivityTaskManager;
import android.app.KeyguardManager;
import android.app.Service;
import android.app.TaskStackListener;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Log;

import java.util.Set;

public class DeviceExtrasService extends Service {
    private static final String TAG = "OnePlusDeviceExtras";
    private static final long CHECK_INTERVAL_MS = 3000;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mUpdate = this::update;
    private boolean mChecking;
    private boolean mCheckAgain;
    private boolean mDestroyed;
    private int mStartId;

    // Accessed on KernelTuning.WORKER.
    private String mForeground;
    private int mLevel;
    private boolean mThermalPending = true;
    private boolean mChargingPending = true;
    private boolean mCorePending = true;
    private boolean mCoreControlled;
    private boolean mCoreDirty;

    private final TaskStackListener mTasks = new TaskStackListener() {
        @Override
        public void onTaskStackChanged() {
            mHandler.post(DeviceExtrasService.this::requestCheck);
        }
    };

    private final BroadcastReceiver mEvents = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            requestCheck();
        }
    };

    static void refresh(Context context) {
        if (DeviceExtras.isSystemUser()) {
            context.startService(new Intent(context, DeviceExtrasService.class));
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        // Battery events also arrive during screen-off charging, when polling can be delayed.
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(mEvents, filter, Context.RECEIVER_NOT_EXPORTED);
        try {
            ActivityTaskManager.getService().registerTaskStackListener(mTasks);
        } catch (RemoteException | SecurityException e) {
            Log.w(TAG, "Failed to register task listener", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!DeviceExtras.isSystemUser()) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        mStartId = startId;
        requestCheck();
        return START_STICKY;
    }

    private void requestCheck() {
        if (mDestroyed || mStartId == 0) return;
        mHandler.removeCallbacks(mUpdate);
        if (mChecking) {
            mCheckAgain = true;
        } else {
            mHandler.post(mUpdate);
        }
    }

    private void update() {
        mChecking = true;
        int startId = mStartId;
        KernelTuning.WORKER.execute(() -> {
            boolean keepRunning = true;
            try {
                keepRunning = updateHardware();
            } catch (RuntimeException e) {
                Log.w(TAG, "Failed to update Device Extras controls", e);
            }
            boolean monitor = keepRunning;
            mHandler.post(() -> completeUpdate(startId, monitor));
        });
    }

    private void completeUpdate(int startId, boolean monitor) {
        mChecking = false;
        if (mDestroyed) return;
        if (mCheckAgain) {
            mCheckAgain = false;
            requestCheck();
        } else if (monitor) {
            mHandler.postDelayed(mUpdate, CHECK_INTERVAL_MS);
        } else {
            stopSelfResult(startId);
        }
    }

    private boolean updateHardware() {
        SharedPreferences prefs = DeviceExtras.prefs(this);
        boolean thermalEnabled = prefs.getBoolean(DeviceExtras.THERMAL_ENABLED, false);
        boolean chargingEnabled = prefs.getBoolean(DeviceExtras.CHARGING_ENABLED, false);
        boolean coreProfiles = CoreProfiles.isEnabled(this) && CoreProfiles.hasProfiles(this);
        if (!KernelTuning.isReady()) {
            return thermalEnabled || chargingEnabled || coreProfiles || mCorePending;
        }

        Set<String> apps = DeviceExtras.apps(prefs);
        PowerManager power = getSystemService(PowerManager.class);
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        boolean interactive = power.isInteractive() && !keyguard.isKeyguardLocked();
        String foreground = interactive && ((thermalEnabled && !apps.isEmpty()) || coreProfiles)
                ? foregroundPackage() : null;

        if (mCorePending || coreProfiles || mCoreControlled || mCoreDirty) {
            boolean coreOk = CoreProfiles.apply(this, foreground, coreProfiles);
            mCorePending = false;
            mCoreDirty = !coreOk;
            mCoreControlled = coreProfiles || !coreOk;
        }

        String thermalForeground = thermalEnabled && !apps.isEmpty() ? foreground : null;
        boolean selected = thermalForeground != null && apps.contains(thermalForeground);
        Intent battery = selected || chargingEnabled ? DeviceExtras.battery(this) : null;
        int previousLevel = thermalForeground != null && thermalForeground.equals(mForeground)
                ? mLevel : 0;
        int level = selected
                ? DeviceExtras.thermalLevel(prefs, DeviceExtras.temperature(battery), previousLevel)
                : 0;
        if (level != 0 || mLevel != 0 || mThermalPending) {
            mThermalPending = !DeviceExtras.applyThermalLevel(level);
        }
        mForeground = thermalForeground;
        mLevel = level;

        if (chargingEnabled || mChargingPending) {
            mChargingPending = !DeviceExtras.applyCharging(prefs, battery) || chargingEnabled;
        }
        return (thermalEnabled && !apps.isEmpty()) || mThermalPending || mChargingPending
                || coreProfiles || mCoreControlled || mCoreDirty;
    }

    private String foregroundPackage() {
        try {
            var task = ActivityTaskManager.getService().getFocusedRootTaskInfo();
            if (task != null && task.userId == UserHandle.USER_SYSTEM && task.topActivity != null) {
                return task.topActivity.getPackageName();
            }
        } catch (RemoteException | SecurityException e) {
            Log.w(TAG, "Failed to read the focused task", e);
        }
        return null;
    }

    @Override
    public void onDestroy() {
        mDestroyed = true;
        mHandler.removeCallbacksAndMessages(null);
        unregisterReceiver(mEvents);
        try {
            ActivityTaskManager.getService().unregisterTaskStackListener(mTasks);
        } catch (RemoteException | SecurityException e) {
            Log.w(TAG, "Failed to unregister task listener", e);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
