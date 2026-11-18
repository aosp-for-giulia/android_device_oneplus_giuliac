/* SPDX-License-Identifier: Apache-2.0 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.settings.oneplus

import android.content.Context
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

private val clusterNames = intArrayOf(
    R.string.cluster_efficiency,
    R.string.cluster_performance_1,
    R.string.cluster_performance_2,
    R.string.cluster_prime,
)
private val clusterCores = listOf(0..1, 2..4, 5..6, 7..7)

private data class CoreState(val online: Boolean?, val writable: Boolean)

@Composable
internal fun CoreControlContent(active: Boolean) {
    val context = LocalContext.current.applicationContext
    val action = rememberHardwareAction()
    val cores = liveSnapshot(emptyList(), active = active) {
        (0..7).map { cpu ->
            val control = KernelTuning.core(cpu)
            val online = when (if (cpu == 0) "1" else control.read()) {
                "1" -> true
                "0" -> false
                else -> null
            }
            CoreState(online, cpu != 0 && control.isWritable)
        }
    }
    val onlineCount = cores.count { it.online == true }
    val ready = liveSnapshot(false, active = active) { KernelTuning.prepare(context) }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        StatusCard(
            value = if (cores.isEmpty()) {
                stringResource(R.string.parts_unavailable)
            } else {
                stringResource(R.string.cores_online, onlineCount, 8)
            },
            icon = R.drawable.ic_cpu,
            summary = stringResource(R.string.core_control_summary),
        )

        clusterCores.forEachIndexed { index, cluster ->
            val clusterList = cluster.toList()
            PartsSectionCard(
                title = stringResource(clusterNames[index]),
                icon = Icons.Rounded.DeveloperBoard,
            ) {
                clusterList.forEachIndexed { itemIndex, cpu ->
                    val state = cores.getOrNull(cpu)
                    PartsSwitchRow(
                        title = stringResource(R.string.cpu_number, cpu),
                        summary = when {
                            cpu == 0 -> stringResource(R.string.cpu_boot_core)
                            state?.online == null -> stringResource(R.string.parts_unavailable)
                            state.online -> stringResource(R.string.cpu_online)
                            else -> stringResource(R.string.cpu_offline)
                        },
                        checked = state?.online == true,
                        enabled = ready && !action.busy && state?.writable == true,
                        index = itemIndex,
                        count = clusterList.size,
                    ) { value ->
                        action.submit({ KernelTuning.setCore(context, cpu, value) })
                    }
                }
            }
        }

        RestoreCard(context, KernelTuning.Group.CORE, ready, action)
    }
}

private data class DomainTables(
    val frequencies: List<String> = emptyList(),
    val governors: List<String> = emptyList(),
)

private data class FrequencyLiveState(
    val current: String,
    val min: String,
    val max: String,
    val governor: String,
    val writableMin: Boolean,
    val writableMax: Boolean,
    val writableGovernor: Boolean,
) {
    constructor(domain: KernelTuning.FrequencyDomain) : this(
        domain.currentFrequency(),
        domain.min.read(),
        domain.max.read(),
        domain.governor.read(),
        domain.min.isWritable,
        domain.max.isWritable,
        domain.governor.isWritable,
    )
}

private data class GpuStats(
    val model: String,
    val utilization: String,
    val temperature: String,
    val thermalLevel: String,
    val busSplit: String,
    val busWritable: Boolean,
) {
    constructor() : this(
        KernelTuning.read(KernelTuning.GPU + "gpu_model"),
        KernelTuning.read(KernelTuning.GPU + "gpu_busy_percentage"),
        KernelTuning.read(KernelTuning.GPU + "temp"),
        KernelTuning.read(KernelTuning.GPU + "thermal_pwrlevel"),
        KernelTuning.BUS_SPLIT.read(),
        KernelTuning.BUS_SPLIT.isWritable,
    )
}

@Composable
internal fun CpuFrequencyContent(active: Boolean) {
    val context = LocalContext.current.applicationContext
    val action = rememberHardwareAction()
    val domains = remember { KernelTuning.CPU_DOMAINS.toList() }
    val readings = remember { domains.map { mutableStateOf<FrequencyLiveState?>(null) } }
    val tables = remember { domains.map { mutableStateOf(DomainTables()) } }
    val ready = liveSnapshot(false, active = active) { KernelTuning.prepare(context) }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        domains.forEachIndexed { index, domain ->
            PollHardware(readings[index], intervalMs = 1_000, refreshKey = null, active = active) {
                FrequencyLiveState(domain)
            }
            val state = readings[index].value
            val readable = state != null && (state.min.isNotEmpty() || state.max.isNotEmpty() ||
                state.governor.isNotEmpty())
            PollHardware(tables[index], intervalMs = null, refreshKey = ready, active = active && readable) {
                DomainTables(domain.frequencies().toList(), domain.governors().toList())
            }
            val cluster = clusterCores[index]
            val cores = if (cluster.first == cluster.last) {
                stringResource(R.string.cpu_number, cluster.first)
            } else {
                stringResource(R.string.cpu_range, cluster.first, cluster.last)
            }
            PartsSectionCard(
                title = stringResource(clusterNames[index]),
                subtitle = cores,
                icon = Icons.Rounded.Memory,
            ) {
                FrequencyControls(
                    context = context,
                    domain = domain,
                    state = state,
                    tables = tables[index].value,
                    enabled = ready && !action.busy,
                    action = action,
                    gpuStats = null,
                )
            }
        }
        RestoreCard(context, KernelTuning.Group.CPU, ready, action)
    }
}

@Composable
internal fun GpuFrequencyContent(active: Boolean) {
    val context = LocalContext.current.applicationContext
    val action = rememberHardwareAction()
    val domain = remember { KernelTuning.GPU_DOMAIN }
    val reading = remember { mutableStateOf<FrequencyLiveState?>(null) }
    val table = remember { mutableStateOf(DomainTables()) }
    val ready = liveSnapshot(false, active = active) { KernelTuning.prepare(context) }
    val gpuStats = liveSnapshot<GpuStats?>(null, active = active) { GpuStats() }

    PollHardware(reading, intervalMs = 1_000, refreshKey = null, active = active) {
        FrequencyLiveState(domain)
    }
    val state = reading.value
    val readable = state != null && (state.min.isNotEmpty() || state.max.isNotEmpty() ||
        state.governor.isNotEmpty())
    PollHardware(table, intervalMs = null, refreshKey = ready, active = active && readable) {
        DomainTables(domain.frequencies().toList(), domain.governors().toList())
    }

    val utilization = gpuStats?.utilization?.removeSuffix("%")?.trim()?.toIntOrNull()
    val validUtil = utilization != null && utilization in 0..100
    val temperature = gpuStats?.temperature?.toIntOrNull()?.takeIf { it > 0 }
    val thermalLevel = gpuStats?.thermalLevel.orEmpty()
    val statCount = (if (temperature != null) 1 else 0) + (if (thermalLevel.isNotEmpty()) 1 else 0)

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        StatusCard(
            title = gpuStats?.model?.ifEmpty { null } ?: stringResource(R.string.gpu_adreno),
            value = if (validUtil) {
                stringResource(R.string.parts_percent, utilization!!)
            } else {
                stringResource(R.string.parts_unavailable)
            },
            icon = R.drawable.ic_gpu_manager,
            summary = stringResource(R.string.gpu_usage),
        )

        if (statCount > 0) {
            PartsSectionCard(
                title = stringResource(R.string.parts_gpu_telemetry_title),
                icon = Icons.Rounded.Thermostat,
            ) {
                var idx = 0
                if (temperature != null) {
                    SegmentedSurface(index = idx++, count = statCount) {
                        ControlRow(
                            title = stringResource(R.string.gpu_temperature),
                            summary = stringResource(R.string.parts_celsius, temperature / 1000.0),
                        )
                    }
                }
                if (thermalLevel.isNotEmpty()) {
                    SegmentedSurface(index = idx, count = statCount) {
                        ControlRow(
                            title = stringResource(R.string.gpu_thermal_level),
                            summary = thermalLevel,
                        )
                    }
                }
            }
        }

        PartsSectionCard(
            title = stringResource(R.string.frequency_controls),
            icon = Icons.Rounded.Speed,
        ) {
            FrequencyControls(
                context = context,
                domain = domain,
                state = state,
                tables = table.value,
                enabled = ready && !action.busy,
                action = action,
                gpuStats = gpuStats,
            )
        }

        RestoreCard(context, KernelTuning.Group.GPU, ready, action)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FrequencyControls(
    context: Context,
    domain: KernelTuning.FrequencyDomain,
    state: FrequencyLiveState?,
    tables: DomainTables,
    enabled: Boolean,
    action: HardwareAction,
    gpuStats: GpuStats?,
) {
    val showGovernor = state == null || !domain.gpu || tables.governors.size > 1
    val hasBusSplit = gpuStats != null && gpuStats.busSplit in listOf("0", "1")
    val totalRows = 3 + (if (showGovernor) 1 else 0) + (if (hasBusSplit) 1 else 0)
    var rowIndex = 0

    SegmentedSurface(index = rowIndex++, count = totalRows) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.current_freq),
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
            Text(
                text = frequencyText(state?.current.orEmpty(), domain.gpu),
                style = MaterialTheme.typography.labelLargeEmphasized.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }

    val locale = LocalConfiguration.current.locales[0]
    val format = stringResource(R.string.parts_mhz)
    val choices = remember(tables.frequencies, domain.gpu, locale, format) {
        tables.frequencies.map { value ->
            value to String.format(locale, format, frequencyMhz(value, domain.gpu))
        }
    }
    listOf(true, false).forEach { minimum ->
        val live = if (minimum) state?.min.orEmpty() else state?.max.orEmpty()
        val opposite = KernelTuning.number(if (minimum) state?.max.orEmpty() else state?.min.orEmpty())
        val options = remember(choices, opposite, minimum) {
            choices.filter { (value, _) ->
                val frequency = KernelTuning.number(value)
                if (minimum) frequency <= opposite else frequency >= opposite
            }
        }
        SegmentedSurface(index = rowIndex++, count = totalRows) {
            OptionRow(
                title = stringResource(if (minimum) R.string.min_freq else R.string.max_freq),
                summary = frequencyText(live, domain.gpu),
                options = options,
                value = live,
                enabled = enabled && state != null && live.isNotEmpty() && opposite > 0 &&
                    (if (minimum) state.writableMin else state.writableMax),
                sheetGesturesEnabled = false,
            ) { value -> action.submit({ KernelTuning.setFrequency(context, domain, minimum, value) }) }
        }
    }

    if (showGovernor) {
        SegmentedSurface(index = rowIndex++, count = totalRows) {
            OptionRow(
                title = stringResource(R.string.governor),
                summary = state?.governor?.ifEmpty { null } ?: stringResource(R.string.parts_unavailable),
                options = remember(tables.governors) { tables.governors.map { it to it } },
                value = state?.governor.orEmpty(),
                enabled = enabled && state != null && state.writableGovernor && tables.governors.size > 1,
            ) { value -> action.submit({ KernelTuning.setGovernor(context, domain, value) }) }
        }
    }

    if (gpuStats != null && gpuStats.busSplit in listOf("0", "1")) {
        PartsSwitchRow(
            title = stringResource(R.string.gpu_bus_split),
            summary = stringResource(R.string.gpu_bus_split_summary),
            checked = gpuStats.busSplit == "1",
            enabled = enabled && gpuStats.busWritable,
            index = rowIndex,
            count = totalRows,
            icon = Icons.Rounded.Tune,
        ) { value -> action.submit({ KernelTuning.setBusSplit(context, value) }) }
    }
}

private fun frequencyMhz(value: String, gpu: Boolean) =
    KernelTuning.number(value) / if (gpu) 1_000_000.0 else 1000.0

@Composable
private fun frequencyText(value: String, gpu: Boolean): String {
    val mhz = frequencyMhz(value, gpu)
    return if (mhz > 0) stringResource(R.string.parts_mhz, mhz)
    else stringResource(R.string.parts_unavailable)
}

@Composable
private fun RestoreCard(
    context: Context,
    group: KernelTuning.Group,
    ready: Boolean,
    action: HardwareAction,
) {
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var restore by remember { mutableStateOf(KernelTuning.appliesOnBoot(context, group)) }

    PartsSectionCard(
        title = stringResource(R.string.parts_startup_title),
        subtitle = if (!ready) stringResource(R.string.parts_wait_for_kernel)
        else stringResource(R.string.parts_startup_subtitle),
        icon = Icons.Rounded.RestartAlt,
    ) {
        PartsSwitchRow(
            title = stringResource(R.string.apply_on_boot),
            summary = stringResource(R.string.apply_on_boot_summary),
            checked = restore,
            enabled = ready && !action.busy,
            index = 0,
            count = 2,
            icon = Icons.Rounded.Tune,
        ) { enabled ->
            action.submit({ KernelTuning.setApplyOnBoot(context, group, enabled) }) {
                restore = enabled
            }
        }
        SegmentedSurface(
            index = 1,
            count = 2,
            enabled = ready && !action.busy,
            onClick = { confirmReset = true },
        ) {
            ControlRow(
                title = stringResource(R.string.parts_reset),
                summary = stringResource(R.string.parts_reset_summary),
                enabled = ready && !action.busy,
                leading = {
                    PartsIconBadge(
                        icon = Icons.Rounded.RestartAlt,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        enabled = ready && !action.busy,
                    )
                },
            )
        }
    }

    if (confirmReset) {
        ResetSheet(ready && !action.busy, onDismiss = { confirmReset = false }) {
            action.submit({ KernelTuning.reset(context, group) })
        }
    }
}
