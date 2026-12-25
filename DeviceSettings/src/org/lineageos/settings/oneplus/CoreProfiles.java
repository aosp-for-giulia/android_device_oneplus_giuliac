/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;

final class CoreProfiles {
    private static final String PREFS = "core_profiles";
    private static final String ENABLED = "enabled";
    private static final String PROFILE_PREFIX = "profile.";
    // CPU 0 is the boot core and cannot be offlined.
    private static final int CPU_MASK = 0xFE;

    private CoreProfiles() {}

    static SharedPreferences prefs(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isEnabled(Context context) {
        return isEnabled(prefs(context));
    }

    static boolean isEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(ENABLED, true);
    }

    static boolean hasProfiles(Context context) {
        return hasProfiles(prefs(context));
    }

    static boolean hasProfiles(SharedPreferences prefs) {
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(PROFILE_PREFIX)) return true;
        }
        return false;
    }

    static int disabledMask(SharedPreferences prefs, String packageName) {
        return prefs.getInt(PROFILE_PREFIX + packageName, 0) & CPU_MASK;
    }

    static Map<String, Integer> profiles(SharedPreferences prefs) {
        Map<String, Integer> profiles = new HashMap<>();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith(PROFILE_PREFIX) || !(entry.getValue() instanceof Integer)) {
                continue;
            }
            int mask = (Integer) entry.getValue() & CPU_MASK;
            if (mask != 0) {
                profiles.put(entry.getKey().substring(PROFILE_PREFIX.length()), mask);
            }
        }
        return profiles;
    }

    static boolean setEnabled(Context context, boolean enabled) {
        if (!prefs(context).edit().putBoolean(ENABLED, enabled).commit()) {
            return false;
        }
        DeviceExtrasService.refresh(context);
        return true;
    }

    static boolean setDisabledMask(Context context, String packageName, int mask) {
        if (packageName == null || packageName.isEmpty()) return false;
        mask &= CPU_MASK;
        SharedPreferences.Editor edit = prefs(context).edit();
        if (mask == 0) {
            edit.remove(PROFILE_PREFIX + packageName);
        } else {
            edit.putInt(PROFILE_PREFIX + packageName, mask);
        }
        if (!edit.commit()) {
            return false;
        }
        DeviceExtrasService.refresh(context);
        return true;
    }

    static boolean apply(Context context, String foreground, boolean profilesActive) {
        if (!KernelTuning.isReady() || !KernelTuning.prepare(context)) return false;
        int disabledMask = KernelTuning.normalDisabledCoreMask(context);
        if (profilesActive && foreground != null) {
            disabledMask |= disabledMask(prefs(context), foreground);
        }
        return KernelTuning.applyCoreStates(context, disabledMask);
    }
}
