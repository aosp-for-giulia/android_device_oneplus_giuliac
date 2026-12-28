/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemProperties;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

final class KernelTuning {
    private static final String TAG = "OnePlusParts";
    private static final String CPU = "/sys/devices/system/cpu/";
    private static final String MSM_PERF = "/sys/kernel/msm_performance/parameters/";
    private static final String MSM_PERF_MIN = MSM_PERF + "cpu_min_freq";
    private static final String MSM_PERF_MAX = MSM_PERF + "cpu_max_freq";
    private static final String CPU_MAX_UNLIMITED = "4294967295";
    static final String GPU = "/sys/class/kgsl/kgsl-3d0/";
    private static final String GPU_DEVFREQ = GPU + "devfreq/";
    private static final String BASELINE_BOOT = "baseline_boot";
    private static final String RESTORED_BOOT = "restored_boot";
    private static final String BASELINE = "baseline.";
    private static final String OVERRIDE = "override.";
    private static final String APPLY = "apply.";

    enum Group { CORE, CPU, GPU }

    static final Control BUS_SPLIT = new Control("gpu.bus_split", GPU + "bus_split");

    static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor();

    // The first CPU and core count of each cpufreq domain are defined by pineapple.dtsi.
    static final FrequencyDomain[] CPU_DOMAINS = {
        new FrequencyDomain(0, 2), new FrequencyDomain(2, 3),
        new FrequencyDomain(5, 2), new FrequencyDomain(7, 1),
    };
    static final FrequencyDomain GPU_DOMAIN = new FrequencyDomain(-1, 0);

    static class Control {
        final String key;
        final String path;

        Control(String key, String path) {
            this.key = key;
            this.path = path;
        }

        String read() {
            return KernelTuning.read(path);
        }

        boolean isWritable() {
            return new File(path).canWrite();
        }

        boolean write(String value) {
            try (FileWriter writer = new FileWriter(path)) {
                writer.write(value);
            } catch (IOException e) {
                Log.w(TAG, "Cannot write " + path, e);
                return false;
            }
            return true;
        }

        boolean set(String value) {
            return value.equals(read()) || (write(value) && value.equals(read()));
        }
    }

    static final class FrequencyDomain {
        final String root;
        final String prefix;
        final Control min;
        final Control max;
        final Control governor;
        final boolean gpu;

        private final int firstCpu;
        private final int cpuCount;
        private volatile String[] cachedFrequencies;
        private volatile String[] cachedGovernors;
        private volatile String[] cachedGpuLevels;

        FrequencyDomain(int firstCpu, int cpuCount) {
            this.firstCpu = firstCpu;
            this.cpuCount = cpuCount;
            gpu = firstCpu < 0;
            String key = gpu ? "gpu" : "cpu" + firstCpu;
            root = gpu ? GPU_DEVFREQ : CPU + "cpufreq/policy" + firstCpu + "/";
            prefix = gpu ? "" : "scaling_";
            if (gpu) {
                // Use KGSL min/max_pwrlevel so PowerHAL devfreq votes do not clobber user limits.
                min = new GpuPowerLevelControl(key + ".min", GPU + "min_pwrlevel");
                max = new GpuPowerLevelControl(key + ".max", GPU + "max_pwrlevel");
            } else {
                // Use msm_performance so PowerHAL scaling_min/max_freq votes stay independent.
                min = new MsmPerfControl(key + ".min", MSM_PERF_MIN, true);
                max = new MsmPerfControl(key + ".max", MSM_PERF_MAX, false);
            }
            governor = new Control(key + ".governor", root + prefix + "governor");
        }

        private String defaultFrequency(boolean minimum) {
            String[] table = frequencies();
            if (gpu) {
                return table.length == 0 ? "" : table[minimum ? 0 : table.length - 1];
            }
            if (minimum) {
                return table.length > 0 ? table[0] : read(root + "cpuinfo_min_freq");
            }
            return table.length > 0 ? table[table.length - 1] : read(root + "cpuinfo_max_freq");
        }

        private String[] gpuPowerLevels() {
            String[] cached = cachedGpuLevels;
            if (cached != null && cached.length > 0) {
                return cached;
            }
            String[] levels = words(read(GPU + "gpu_available_frequencies"));
            if (levels.length > 0) {
                cachedGpuLevels = levels;
            }
            return levels;
        }

        private final class MsmPerfControl extends Control {
            private final boolean minimum;

            MsmPerfControl(String key, String path, boolean minimum) {
                super(key, path);
                this.minimum = minimum;
            }

            @Override
            boolean isWritable() {
                return super.isWritable() && new File(root + "scaling_cur_freq").exists();
            }

            @Override
            String read() {
                if (!new File(root + "scaling_cur_freq").exists()) {
                    return "";
                }
                String fallback = defaultFrequency(minimum);
                long fallbackVal = number(fallback);
                if (fallbackVal <= 0) {
                    return "";
                }
                String[] entries = words(KernelTuning.read(path));
                long resolved = -1;
                for (String entry : entries) {
                    int colon = entry.indexOf(':');
                    if (colon <= 0) {
                        continue;
                    }
                    int cpu = (int) number(entry.substring(0, colon));
                    if (cpu < firstCpu || cpu >= firstCpu + cpuCount) {
                        continue;
                    }
                    resolved = number(entry.substring(colon + 1));
                    if (cpu == firstCpu) {
                        break;
                    }
                }
                if (resolved < 0) {
                    return "";
                }
                if (minimum) {
                    return resolved == 0 ? fallback : String.valueOf(resolved);
                }
                return resolved == 0 || resolved >= fallbackVal
                        ? fallback : String.valueOf(resolved);
            }

            @Override
            boolean write(String value) {
                String def = defaultFrequency(minimum);
                String target = value;
                if (minimum && number(value) <= 0) {
                    target = "0";
                } else if (!minimum && (value.equals(def) || number(value) <= 0)) {
                    target = CPU_MAX_UNLIMITED;
                }
                StringBuilder payload = new StringBuilder();
                for (int cpu = firstCpu; cpu < firstCpu + cpuCount; cpu++) {
                    if (payload.length() > 0) {
                        payload.append(' ');
                    }
                    payload.append(cpu).append(':').append(target);
                }
                return payload.length() > 0 && super.write(payload.toString());
            }
        }

        private final class GpuPowerLevelControl extends Control {
            GpuPowerLevelControl(String key, String path) {
                super(key, path);
            }

            @Override
            String read() {
                int level = (int) number(KernelTuning.read(path));
                String[] levels = gpuPowerLevels();
                return level >= 0 && level < levels.length ? levels[level] : "";
            }

            @Override
            boolean write(String value) {
                String[] levels = gpuPowerLevels();
                for (int i = 0; i < levels.length; i++) {
                    if (levels[i].equals(value)) {
                        return super.write(String.valueOf(i));
                    }
                }
                return false;
            }
        }

        String currentFrequency() {
            return read(root + (gpu ? "cur_freq" : "scaling_cur_freq"));
        }

        String[] frequencies() {
            String[] cached = cachedFrequencies;
            if (cached != null && cached.length > 0) {
                return cached;
            }
            TreeSet<Long> values = new TreeSet<>();
            String table = read(root + prefix + "available_frequencies");
            if (!gpu) {
                table += " " + read(root + "scaling_boost_frequencies");
                table += " " + read(root + "cpuinfo_max_freq");
            }
            for (String value : words(table.trim())) {
                long frequency = number(value);
                if (frequency > 0) {
                    values.add(frequency);
                }
            }
            String[] result = values.stream().map(String::valueOf).toArray(String[]::new);
            if (result.length > 0) {
                cachedFrequencies = result;
            }
            return result;
        }

        String[] governors() {
            String[] cached = cachedGovernors;
            if (cached != null && cached.length > 0) {
                return cached;
            }
            String[] governors = words(read(root + prefix + "available_governors"));
            if (governors.length > 0) {
                cachedGovernors = governors;
            }
            return governors;
        }

        private boolean writeLimits(String newMin, String newMax) {
            // Both attributes report effective limits, including external QoS constraints.
            // A successful write can therefore be followed by a different live value.
            if (newMin == null && newMax == null) {
                return true;
            }
            if (newMin != null && newMax != null && number(newMin) > number(max.read())) {
                return max.write(newMax) && min.write(newMin);
            }
            return (newMin == null || min.write(newMin))
                    && (newMax == null || max.write(newMax));
        }
    }

    static Control core(int cpu) {
        return new Control("online" + cpu, CPU + "cpu" + cpu + "/online");
    }

    private KernelTuning() {}

    static boolean isReady() {
        return SystemProperties.getBoolean("vendor.oneplus.parts.ready", false);
    }

    static String read(String path) {
        try (BufferedReader reader = new BufferedReader(new FileReader(path))) {
            String value = reader.readLine();
            return value == null ? "" : value.trim();
        } catch (IOException e) {
            return "";
        }
    }

    static long number(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String[] words(String value) {
        return value.isEmpty() ? new String[0] : value.split("\\s+");
    }

    private static SharedPreferences prefs(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("kernel_tuning", Context.MODE_PRIVATE);
    }

    private static List<FrequencyDomain> domains() {
        List<FrequencyDomain> domains = new ArrayList<>(Arrays.asList(CPU_DOMAINS));
        domains.add(GPU_DOMAIN);
        return domains;
    }

    private static boolean captureBaseline(Context context) {
        SharedPreferences prefs = prefs(context);
        int boot = bootCount(context);
        if (prefs.getInt(BASELINE_BOOT, -1) == boot) {
            return true;
        }
        SharedPreferences.Editor edit = prefs.edit().putInt(BASELINE_BOOT, boot);
        for (FrequencyDomain domain : domains()) {
            Group group = domain.gpu ? Group.GPU : Group.CPU;
            // Post-boot initializes msm_performance to the default CPU floors while PowerHAL
            // leaves scaling_min_freq at hardware minimum so Parts can also select lower OPPs.
            String minBaseline = domain.gpu ? "" : domain.min.read();
            if (minBaseline.isEmpty()) {
                minBaseline = domain.defaultFrequency(true);
            }
            capture(prefs, edit, group, domain.min, minBaseline);
            capture(prefs, edit, group, domain.max, domain.defaultFrequency(false));
            capture(prefs, edit, group, domain.governor);
        }
        capture(prefs, edit, Group.GPU, BUS_SPLIT);
        for (int cpu = 1; cpu < 8; cpu++) {
            capture(prefs, edit, Group.CORE, core(cpu));
        }
        return edit.commit();
    }

    private static int bootCount(Context context) {
        return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    private static void capture(SharedPreferences prefs, SharedPreferences.Editor edit,
            Group group, Control control) {
        capture(prefs, edit, group, control, control.read());
    }

    private static void capture(SharedPreferences prefs, SharedPreferences.Editor edit,
            Group group, Control control, String value) {
        if (!prefs.getBoolean(APPLY + group.name(), false)) {
            edit.remove(OVERRIDE + control.key);
        }
        if (value.isEmpty()) {
            edit.remove(BASELINE + control.key);
        } else {
            edit.putString(BASELINE + control.key, value);
        }
    }

    private static String override(SharedPreferences prefs, Control control) {
        return prefs.getString(OVERRIDE + control.key, null);
    }

    private static String baseline(SharedPreferences prefs, Control control) {
        return prefs.getString(BASELINE + control.key, null);
    }

    static String requestedLimit(Context context, Control control) {
        SharedPreferences prefs = prefs(context);
        return prefs.getString(OVERRIDE + control.key, prefs.getString(BASELINE + control.key, ""));
    }

    static boolean setFrequency(Context context, FrequencyDomain domain, boolean minimum,
            String value) {
        if (!prepare(context)
                || !Arrays.asList(domain.frequencies()).contains(value)) {
            return false;
        }
        Control control = minimum ? domain.min : domain.max;
        Control other = minimum ? domain.max : domain.min;
        SharedPreferences prefs = prefs(context);
        String previous = control.read();
        long otherLimit = number(requestedLimit(context, other));
        if (baseline(prefs, control) == null || number(previous) <= 0 || otherLimit <= 0
                || (minimum ? number(value) > otherLimit : number(value) < otherLimit)
                || !control.write(value)) {
            return false;
        }
        // SharedPreferences changes its in-memory map even if the disk commit fails.
        String previousOverride = override(prefs, control);
        if (prefs.edit().putString(OVERRIDE + control.key, value).commit()) {
            return true;
        }
        control.write(previousOverride != null ? previousOverride : defaultLimit(prefs, domain, control));
        prefs.edit().putString(OVERRIDE + control.key, previousOverride).commit();
        return false;
    }

    static boolean setGovernor(Context context, FrequencyDomain domain, String value) {
        return Arrays.asList(domain.governors()).contains(value)
                && setControl(context, domain.governor, value);
    }

    static boolean setCore(Context context, int cpu, boolean online) {
        return cpu > 0 && cpu < 8 && setControl(context, core(cpu), online ? "1" : "0");
    }

    static int normalDisabledCoreMask(Context context) {
        SharedPreferences prefs = prefs(context);
        int mask = 0;
        for (int cpu = 1; cpu < 8; cpu++) {
            Control control = core(cpu);
            String value = override(prefs, control);
            if (value == null) value = baseline(prefs, control);
            if ("0".equals(value)) mask |= 1 << cpu;
        }
        return mask;
    }

    // Applies optional per-app offline cores on top of the normal Core Control state.
    static boolean applyCoreStates(Context context, int disabledMask) {
        if (!prepare(context)) return false;
        boolean changed = true;
        for (int cpu = 1; cpu < 8; cpu++) {
            if ((disabledMask & (1 << cpu)) != 0) continue;
            Control control = core(cpu);
            if (!"1".equals(control.read())) changed &= control.set("1");
        }
        for (int cpu = 7; cpu >= 1; cpu--) {
            if ((disabledMask & (1 << cpu)) == 0) continue;
            Control control = core(cpu);
            if (!"0".equals(control.read())) changed &= control.set("0");
        }
        for (int cpu = 1; cpu < 8; cpu++) {
            String expected = (disabledMask & (1 << cpu)) != 0 ? "0" : "1";
            if (!expected.equals(core(cpu).read())) {
                Log.w(TAG, "Cannot set CPU" + cpu + " online state to " + expected);
                changed = false;
            }
        }
        return changed;
    }

    private static boolean setControl(Context context, Control control, String value) {
        if (!prepare(context)) {
            return false;
        }
        SharedPreferences prefs = prefs(context);
        String previous = control.read();
        if (baseline(prefs, control) == null || previous.isEmpty() || !control.set(value)) {
            return false;
        }
        String previousOverride = override(prefs, control);
        if (prefs.edit().putString(OVERRIDE + control.key, value).commit()) {
            return true;
        }
        control.set(previous);
        prefs.edit().putString(OVERRIDE + control.key, previousOverride).commit();
        return false;
    }

    static boolean setBusSplit(Context context, boolean enabled) {
        return setControl(context, BUS_SPLIT, enabled ? "1" : "0");
    }

    static boolean appliesOnBoot(Context context, Group group) {
        return prefs(context).getBoolean(APPLY + group.name(), false);
    }

    static boolean setApplyOnBoot(Context context, Group group, boolean enabled) {
        return prepare(context)
                && prefs(context).edit().putBoolean(APPLY + group.name(), enabled).commit();
    }

    // The boot service and UI both call this before changing or reading state.
    static synchronized boolean prepare(Context context) {
        if (!isReady()) {
            return false;
        }
        SharedPreferences prefs = prefs(context);
        int boot = bootCount(context);
        if (prefs.getInt(RESTORED_BOOT, -1) == boot) {
            return true;
        }
        if (!captureBaseline(context)) {
            return false;
        }
        if (prefs.getAll().keySet().stream().anyMatch(key -> key.startsWith(OVERRIDE))) {
            restore(prefs);
        }
        return prefs.edit().putInt(RESTORED_BOOT, boot).commit();
    }

    private static void restore(SharedPreferences prefs) {
        applyCores(prefs, "1", false);
        for (FrequencyDomain domain : domains()) {
            List<String> options = Arrays.asList(domain.frequencies());
            String min = validOverride(prefs, domain.min, options);
            String max = validOverride(prefs, domain.max, options);
            if (!domain.writeLimits(min, max)) {
                Log.w(TAG, "Cannot restore frequency limits for " + domain.root);
            }
            String governor = validOverride(prefs, domain.governor, Arrays.asList(domain.governors()));
            if (governor != null && !domain.governor.set(governor)) {
                Log.w(TAG, "Cannot restore governor for " + domain.root);
            }
        }
        String busSplit = override(prefs, BUS_SPLIT);
        if (busSplit != null && !BUS_SPLIT.set(busSplit)) {
            Log.w(TAG, "Cannot restore GPU bus split");
        }
        applyCores(prefs, "0", false);
    }

    private static String validOverride(SharedPreferences prefs, Control control,
            List<String> options) {
        String value = override(prefs, control);
        return value != null && options.contains(value) ? value : null;
    }

    static boolean reset(Context context, Group group) {
        if (!prepare(context)) {
            return false;
        }
        SharedPreferences prefs = prefs(context);
        if (group == Group.CORE) {
            return applyCores(prefs, "1", true) & applyCores(prefs, "0", true);
        }
        boolean success = true;
        for (FrequencyDomain domain : group == Group.GPU
                ? List.of(GPU_DOMAIN) : Arrays.asList(CPU_DOMAINS)) {
            String min = resetLimit(prefs, domain, domain.min);
            String max = resetLimit(prefs, domain, domain.max);
            if (domain.writeLimits(min, max)) {
                success &= clearOverride(prefs, domain.min, min);
                success &= clearOverride(prefs, domain.max, max);
            } else {
                // The first bound may have been written before the second failed.
                domain.writeLimits(min == null ? null : rollbackLimit(prefs, domain, domain.min),
                        max == null ? null : rollbackLimit(prefs, domain, domain.max));
                success = false;
            }
            success &= resetControl(prefs, domain.governor);
        }
        return group == Group.GPU ? resetControl(prefs, BUS_SPLIT) & success : success;
    }

    private static String resetLimit(SharedPreferences prefs, FrequencyDomain domain,
            Control control) {
        return override(prefs, control) == null ? null : defaultLimit(prefs, domain, control);
    }

    private static String defaultLimit(SharedPreferences prefs, FrequencyDomain domain,
            Control control) {
        return baseline(prefs, control);
    }

    private static String rollbackLimit(SharedPreferences prefs, FrequencyDomain domain,
            Control control) {
        String saved = override(prefs, control);
        return saved != null ? saved : defaultLimit(prefs, domain, control);
    }

    private static boolean resetControl(SharedPreferences prefs, Control control) {
        if (override(prefs, control) == null) {
            return true;
        }
        String value = baseline(prefs, control);
        return value != null && control.set(value) && clearOverride(prefs, control, value);
    }

    private static boolean clearOverride(SharedPreferences prefs, Control control, String value) {
        return value == null ? override(prefs, control) == null
                : prefs.edit().remove(OVERRIDE + control.key).commit();
    }

    private static boolean applyCores(SharedPreferences prefs, String state, boolean reset) {
        boolean success = true;
        for (int cpu = 1; cpu < 8; cpu++) {
            Control control = core(cpu);
            if (override(prefs, control) == null) {
                continue;
            }
            String value = reset ? baseline(prefs, control) : override(prefs, control);
            if (state.equals(value)) {
                success &= control.set(value) && (!reset || clearOverride(prefs, control, value));
            } else if (value == null) {
                success = false;
            }
        }
        return success;
    }
}
