/*
 * SPDX-FileCopyrightText: 2024-2026 Lunaris AOSP
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.oneplus;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.UserHandle;

import java.util.Collections;
import java.util.Set;

final class DeviceExtras {
    static final String THERMAL_ENABLED = "thermal_enabled";
    static final String CHARGING_ENABLED = "charging_enabled";
    static final String CHARGING_PROFILE = "charging_profile";
    static final String CHARGING_RAMP_ENABLED = "charging_ramp_enabled";
    static final String THERMAL_APPS = "thermal_apps";
    private static final String OTG_ENABLED = "otg_enabled";

    static final String[] THRESHOLD_KEYS = {"warm", "high", "critical"};
    static final int[] DEFAULT_THRESHOLDS = {40, 43, 45};
    static final int MIN_THRESHOLD = 35;
    static final int MAX_THRESHOLD = 60;
    static final int UNKNOWN_TEMPERATURE = Integer.MIN_VALUE;

    // Profiles follow the 23851 charger tables: level 1 is the lowest current.
    static final String[] CHARGING_PROFILES = {"slow", "mid", "balanced", "fast"};
    static final int[] CHARGING_THRESHOLDS = {30, 35, 38, 40};
    private static final int[] CHARGING_LEVELS = {1, 2, 3, 3};
    static final String[] CHARGING_RAMP_KEYS = {
        "charging_ramp_light", "charging_ramp_mid", "charging_ramp_slow",
    };
    static final int[] DEFAULT_CHARGING_RAMP_THRESHOLDS = {35, 39, 43};
    static final int MIN_CHARGING_RAMP_THRESHOLD = 28;
    static final int MAX_CHARGING_RAMP_THRESHOLD = 44;
    private static final int CHARGING_PAUSE_TEMP = 480;
    private static final int CHARGING_RESUME_TEMP = 460;
    private static final String CHARGING_PAUSE = "-1";
    private static final String CLEAR = "0";
    private static final String CHARGER = "/sys/devices/virtual/oplus_chg/";
    private static final String USB_POWER_SUPPLY = "/sys/class/power_supply/usb/";
    private static final String PUMP_INPUT_CURRENTS = "/proc/charger/cp:0/iin";
    private static final int WIRED_PLUG_TYPES = BatteryManager.BATTERY_PLUGGED_AC
            | BatteryManager.BATTERY_PLUGGED_USB;
    private static final IntentFilter BATTERY_FILTER =
            new IntentFilter(Intent.ACTION_BATTERY_CHANGED);

    static final KernelTuning.Control CHARGE_LIMIT = new KernelTuning.Control("charge_limit",
            CHARGER + "battery/device_extras_charge_limit");
    private static final KernelTuning.Control OTG =
            new KernelTuning.Control("otg", CHARGER + "usb/otg_switch");
    private static final KernelTuning.Control[] CPU_LIMITS = new KernelTuning.Control[4];
    private static final KernelTuning.Control GPU_LIMIT =
            new KernelTuning.Control("thermal_gpu", KernelTuning.GPU + "app_thermal_max_freq");
    private static final int[] CPU_CAP_PERCENT = {85, 72, 58};
    private static final int[] GPU_CAP_PERCENT = {78, 65, 48};
    // CPU ids covered by policy0, policy2, policy5 and policy7 respectively.
    private static final int[] POLICY_START = {0, 2, 5, 7, 8};

    static {
        for (int i = 0; i < CPU_LIMITS.length; i++) {
            CPU_LIMITS[i] = new KernelTuning.Control("thermal_cpu" + POLICY_START[i],
                    KernelTuning.CPU_DOMAINS[i].root + "app_thermal_max_freq");
        }
    }

    private DeviceExtras() {}

    static boolean isSystemUser() {
        return UserHandle.myUserId() == UserHandle.USER_SYSTEM;
    }

    static SharedPreferences prefs(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("device_extras", Context.MODE_PRIVATE);
    }

    static boolean setEnabled(Context context, String key, boolean enabled) {
        if (!isSystemUser() || (enabled && !(THERMAL_ENABLED.equals(key)
                ? thermalSupported() : chargingSupported()))) {
            return false;
        }
        if (!prefs(context).edit().putBoolean(key, enabled).commit()) {
            return false;
        }
        DeviceExtrasService.refresh(context);
        return true;
    }

    static boolean thermalSupported() {
        if (!isSystemUser() || !KernelTuning.isReady() || !GPU_LIMIT.isWritable()) {
            return false;
        }
        for (KernelTuning.Control cpu : CPU_LIMITS) {
            if (!cpu.isWritable()) return false;
        }
        return true;
    }

    static boolean chargingSupported() {
        return isSystemUser() && KernelTuning.isReady()
                && CHARGE_LIMIT.isWritable() && !CHARGE_LIMIT.read().isEmpty();
    }

    static Set<String> apps(SharedPreferences prefs) {
        return prefs.getStringSet(THERMAL_APPS, Collections.emptySet());
    }

    static int[] thresholds(SharedPreferences prefs) {
        return readThresholds(prefs, THRESHOLD_KEYS, DEFAULT_THRESHOLDS, MIN_THRESHOLD, MAX_THRESHOLD);
    }

    static int[] chargingRampThresholds(SharedPreferences prefs) {
        return readThresholds(prefs, CHARGING_RAMP_KEYS, DEFAULT_CHARGING_RAMP_THRESHOLDS,
                MIN_CHARGING_RAMP_THRESHOLD, MAX_CHARGING_RAMP_THRESHOLD);
    }

    private static int[] readThresholds(SharedPreferences prefs, String[] keys, int[] defaults,
            int minBase, int maxBase) {
        int[] values = new int[keys.length];
        for (int i = 0; i < values.length; i++) {
            int stored = prefs.getInt(keys[i], defaults[i]);
            int min = i == 0 ? minBase : values[i - 1] + 1;
            values[i] = Math.min(maxBase + i, Math.max(min, stored));
        }
        return values;
    }

    static int thermalLevel(SharedPreferences prefs, int temperature, int previous) {
        return thresholdLevel(thresholds(prefs), temperature, previous);
    }

    private static int thresholdLevel(int[] thresholds, int temperature, int previous) {
        if (temperature == UNKNOWN_TEMPERATURE) return 0;
        for (int i = thresholds.length - 1; i >= 0; i--) {
            // Apply on the threshold and leave the level 1 °C below it.
            if (temperature >= thresholds[i] * 10 - (previous > i ? 10 : 0)) return i + 1;
        }
        return 0;
    }

    static boolean applyThermalLevel(int level) {
        boolean success = true;
        for (int i = 0; i < CPU_LIMITS.length; i++) {
            if (policyOnline(i)) {
                success &= applyFrequency(CPU_LIMITS[i], KernelTuning.CPU_DOMAINS[i],
                        level == 0 ? 0 : CPU_CAP_PERCENT[level - 1]);
            }
        }
        return applyFrequency(GPU_LIMIT, KernelTuning.GPU_DOMAIN,
                level == 0 ? 0 : GPU_CAP_PERCENT[level - 1]) & success;
    }

    private static boolean policyOnline(int policy) {
        if (policy == 0) return true; // CPU0 cannot be offlined by OnePlus Parts.
        for (int cpu = POLICY_START[policy]; cpu < POLICY_START[policy + 1]; cpu++) {
            if (!CLEAR.equals(KernelTuning.core(cpu).read())) return true;
        }
        return false; // The Qualcomm driver clears the vote when the policy goes offline.
    }

    private static boolean applyFrequency(KernelTuning.Control control,
            KernelTuning.FrequencyDomain domain, int percent) {
        String current = control.read();
        if (current.isEmpty()) return !control.isWritable() && percent == 0;
        long target = 0;
        if (percent > 0) {
            String[] frequencies = domain.frequencies();
            if (frequencies.length == 0) return false;
            long ceiling = KernelTuning.number(frequencies[frequencies.length - 1]) * percent / 100;
            target = KernelTuning.number(frequencies[0]);
            for (String frequency : frequencies) {
                long candidate = KernelTuning.number(frequency);
                if (candidate > ceiling) break;
                target = candidate;
            }
            // KGSL stores the vote rounded up to kHz, while its sysfs API uses Hz.
            if (domain.gpu) target = (target + 999) / 1000 * 1000;
        }
        String value = Long.toString(target);
        return value.equals(current) || control.write(value);
    }

    static Intent battery(Context context) {
        return context.registerReceiver(null, BATTERY_FILTER);
    }

    static int temperature(Intent battery) {
        if (battery == null || !battery.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false)) {
            return UNKNOWN_TEMPERATURE;
        }
        return battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, UNKNOWN_TEMPERATURE);
    }

    static boolean isWired(Intent battery) {
        return battery != null
                && (battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) & WIRED_PLUG_TYPES) != 0;
    }

    static Double usbInputWatts(Intent battery) {
        if (!isWired(battery)
                || !"1".equals(KernelTuning.read(USB_POWER_SUPPLY + "online"))) {
            return null;
        }

        long microvolts = KernelTuning.number(KernelTuning.read(USB_POWER_SUPPLY + "voltage_now"));
        long microamps = KernelTuning.number(KernelTuning.read(USB_POWER_SUPPLY + "current_now"));
        if (microvolts <= 0) return null;
        double watts = (double) microvolts * microamps / 1_000_000_000_000.0;
        if (watts >= 0.05 || battery.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
                != BatteryManager.BATTERY_STATUS_CHARGING) {
            return microamps >= 0 ? watts : null;
        }

        // The buck charger can read zero while the parallel SuperVOOC pumps carry the load.
        String[] currents = KernelTuning.read(PUMP_INPUT_CURRENTS).split(",", -1);
        double milliamps = 0;
        for (String current : currents) {
            long pumpMilliamps = KernelTuning.number(current);
            if (pumpMilliamps < 0) return null;
            milliamps += pumpMilliamps;
        }
        double pumpWatts = microvolts * milliamps / 1_000_000_000.0;
        return pumpWatts >= 0.05 ? pumpWatts : null;
    }

    static boolean applyCharging(SharedPreferences prefs, Intent battery) {
        String current = CHARGE_LIMIT.read();
        boolean enabled = prefs.getBoolean(CHARGING_ENABLED, false);
        if (current.isEmpty()) return !enabled && !CHARGE_LIMIT.isWritable();

        String target = CLEAR;
        if (enabled) {
            if (battery == null) return true;
            int plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            if (plugged != 0) {
                int temp = temperature(battery);
                if (temp == UNKNOWN_TEMPERATURE) return true;
                if (temp >= CHARGING_PAUSE_TEMP
                        || (temp >= CHARGING_RESUME_TEMP && CHARGING_PAUSE.equals(current))) {
                    target = CHARGING_PAUSE;
                } else if ((plugged & WIRED_PLUG_TYPES) != 0) {
                    if (isChargingRampEnabled(prefs)) {
                        int level = thresholdLevel(chargingRampThresholds(prefs), temp,
                                previousRampLevel(current));
                        target = level == 0 ? CLEAR : Integer.toString(4 - level);
                    } else {
                        int profile = chargingProfile(prefs);
                        if (temp >= CHARGING_THRESHOLDS[profile] * 10) {
                            target = Integer.toString(CHARGING_LEVELS[profile]);
                        }
                    }
                }
            }
        }
        return target.equals(current) || CHARGE_LIMIT.write(target);
    }

    private static int previousRampLevel(String current) {
        return switch (current) {
            case "3" -> 1;
            case "2" -> 2;
            case "1", CHARGING_PAUSE -> 3;
            default -> 0;
        };
    }

    static boolean isChargingRampEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(CHARGING_RAMP_ENABLED, false);
    }

    static int chargingProfile(SharedPreferences prefs) {
        String value = prefs.getString(CHARGING_PROFILE, CHARGING_PROFILES[1]);
        for (int i = 0; i < CHARGING_PROFILES.length; i++) {
            if (CHARGING_PROFILES[i].equals(value)) return i;
        }
        return 1;
    }

    static Boolean otgEnabled() {
        if (!isSystemUser() || !KernelTuning.isReady() || !OTG.isWritable()) return null;
        return switch (OTG.read()) {
            case "1" -> true;
            case "0" -> false;
            default -> null;
        };
    }

    static boolean setOtg(Context context, boolean enabled) {
        Boolean previous = otgEnabled();
        if (previous == null || !OTG.set(enabled ? "1" : CLEAR)) return false;
        if (prefs(context).edit().putBoolean(OTG_ENABLED, enabled).commit()) return true;
        OTG.set(previous ? "1" : CLEAR);
        return false;
    }

    static void restoreOtg(Context context) {
        SharedPreferences prefs = prefs(context);
        if (prefs.contains(OTG_ENABLED) && otgEnabled() != null) {
            OTG.set(prefs.getBoolean(OTG_ENABLED, false) ? "1" : CLEAR);
        }
    }
}
