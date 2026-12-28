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
internal fun CoreControlContent(active: Boolean, onOpenProfiles: () -> Unit) {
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

        PartsSectionCard(
            title = stringResource(R.string.core_control_profiles_title),
            icon = Icons.Rounded.Apps,
        ) {
            PartsNavRow(
                title = stringResource(R.string.core_control_profiles_title),
                summary = stringResource(R.string.core_control_profiles_summary),
                index = 0,
                count = 1,
                icon = Icons.Rounded.Memory,
                onClick = onOpenProfiles,
            )
        }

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

private data class CoreProfilesState(
    val enabled: Boolean = true,
    val profiles: Map<String, Int> = emptyMap(),
)

private enum class CoreProfilePreset(val mask: Int, val label: Int) {
    ALL(0, R.string.core_profile_preset_all),
    NO_PRIME(1 shl 7, R.string.core_profile_preset_no_prime),
    EFFICIENCY((1 shl 5) or (1 shl 6) or (1 shl 7), R.string.core_profile_preset_efficiency),
    EXTREME_SAVER(
        (1 shl 2) or (1 shl 3) or (1 shl 4) or (1 shl 5) or (1 shl 6) or (1 shl 7),
        R.string.core_profile_preset_extreme_saver,
    ),
}

private fun presetFor(mask: Int): CoreProfilePreset? =
    CoreProfilePreset.entries.firstOrNull { it.mask == mask }

private fun coreList(mask: Int): String =
    (1..7).filter { (mask and (1 shl it)) != 0 }.joinToString(", ") { it.toString() }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CoreProfilesScreen(active: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { CoreProfiles.prefs(context) }
    val action = rememberHardwareAction()
    var query by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var appsRevision by rememberSaveable { mutableIntStateOf(0) }
    val ready = liveSnapshot(false, active = active) { KernelTuning.prepare(context) }
    val state = liveSnapshot<CoreProfilesState?>(null, intervalMs = null, refreshKey = revision, active = active) {
        CoreProfilesState(CoreProfiles.isEnabled(prefs), CoreProfiles.profiles(prefs))
    }
    val currentState = state ?: CoreProfilesState()
    val appsResult = liveSnapshot<Result<List<LaunchableApp>>?>(
        null, intervalMs = null, refreshKey = appsRevision, active = active,
    ) {
        try {
            Result.success(installedApps(context))
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            Log.w("OnePlusParts", "Cannot load installed apps", e)
            Result.failure(e)
        }
    }
    val apps = appsResult?.getOrNull()
    val pinnedConfigured = remember(state != null && apps != null) {
        if (state != null && apps != null) state.profiles.keys.toSet() else null
    }
    val configuredCount = remember(apps, currentState.profiles) {
        apps?.count { (currentState.profiles[it.packageName] ?: 0) != 0 } ?: currentState.profiles.size
    }
    val matching = remember(apps, query) {
        val list = apps.orEmpty()
        if (query.isBlank()) list
        else list.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }
    val listState = rememberLazyListState()

    PartsScaffold(
        title = R.string.core_control_profiles_title,
        onBack = onBack,
        listState = listState,
        forceTitle = appsResult == null || appsResult.isFailure,
    ) { padding ->
        PartsList(padding, listState) {
            item(key = "heading") {
                Column(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    PartsPageHeading(
                        title = stringResource(R.string.core_control_profiles_title),
                        subtitle = stringResource(R.string.core_profiles_enable_summary),
                        badgeText = pluralStringResource(
                            R.plurals.core_profiles_configured,
                            configuredCount,
                            configuredCount,
                        ),
                        badgeIcon = Icons.Rounded.Memory,
                    )
                    LiveCoreProfilesBanner(active, ready, currentState.enabled, configuredCount)
                    MasterSwitchCard(
                        title = stringResource(R.string.core_control_profiles_title),
                        summary = stringResource(R.string.core_profiles_enable_summary),
                        icon = R.drawable.ic_cpu,
                        checked = currentState.enabled,
                        enabled = ready && !action.busy,
                    ) { enabled ->
                        action.submit({ CoreProfiles.setEnabled(context, enabled) }) { revision++ }
                    }
                    CoreProfileDescriptions()
                    if (!apps.isNullOrEmpty()) {
                        PartsSearchBar(query, { query = it }, R.string.core_profile_search_apps)
                    }
                }
            }

            if (appsResult == null || (appsResult.isSuccess && state == null)) {
                item(key = "loading") {
                    PartsLoadingState(stringResource(R.string.core_profile_loading_apps))
                }
            } else if (appsResult.isFailure) {
                item(key = "error") {
                    PartsErrorState(
                        message = stringResource(R.string.core_profiles_load_failed),
                        actionLabel = stringResource(R.string.core_profiles_retry),
                        onRetry = { appsRevision++ },
                    )
                }
            } else if (matching.isEmpty()) {
                item(key = "empty") {
                    PartsEmptyState(
                        icon = Icons.Rounded.Apps,
                        title = stringResource(
                            if (apps.isNullOrEmpty()) R.string.core_profile_no_apps
                            else R.string.core_profile_no_app_matches,
                        ),
                    )
                }
            } else {
                partitionedItems(
                    items = matching,
                    pinnedConfigured = pinnedConfigured.orEmpty(),
                    key = { it.packageName },
                    configuredLabel = R.string.parts_group_configured,
                    otherLabel = R.string.parts_group_other_apps,
                    allLabel = R.string.parts_group_all_apps,
                ) { index, count, app ->
                    val mask = currentState.profiles[app.packageName] ?: 0
                    CoreProfileRow(
                        index = index,
                        count = count,
                        app = app,
                        mask = mask,
                        enabled = ready && !action.busy,
                        modifier = Modifier.animateItem(),
                    ) { newMask ->
                        action.submit({ CoreProfiles.setDisabledMask(context, app.packageName, newMask) }) {
                            revision++
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveCoreProfilesBanner(
    active: Boolean,
    ready: Boolean,
    enabled: Boolean,
    configuredCount: Int,
) {
    val onlineCount = liveSnapshot<Int?>(null, active = active) {
        var online = 0
        for (cpu in 0..7) {
            val state = if (cpu == 0) "1" else KernelTuning.core(cpu).read()
            when (state) {
                "1" -> online++
                "0" -> {}
                else -> return@liveSnapshot null
            }
        }
        online
    }
    val (container, content, iconBg, iconFg) = when {
        !ready -> listOf(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            MaterialTheme.colorScheme.tertiary,
            MaterialTheme.colorScheme.onTertiary,
        )
        !enabled -> listOf(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> listOf(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
    StatusCard(
        title = stringResource(R.string.core_profiles_status_title),
        value = when {
            !ready -> stringResource(R.string.core_profiles_status_starting)
            !enabled -> stringResource(R.string.core_profiles_status_paused)
            configuredCount == 0 -> stringResource(R.string.core_profiles_status_none)
            else -> pluralStringResource(R.plurals.core_profiles_configured, configuredCount, configuredCount)
        },
        summary = when {
            !ready -> stringResource(R.string.parts_wait_for_kernel)
            !enabled && configuredCount > 0 ->
                pluralStringResource(R.plurals.core_profiles_paused_saved, configuredCount, configuredCount)
            else -> null
        },
        badge = onlineCount?.let { stringResource(R.string.core_profiles_online_badge, it, 8) },
        icon = R.drawable.ic_cpu,
        containerColor = container,
        contentColor = content,
        iconContainerColor = iconBg,
        iconContentColor = iconFg,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CoreProfileDescriptions() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "core_profiles_disclosure",
    )
    val disclosureState = stringResource(if (expanded) R.string.parts_expanded else R.string.parts_collapsed)
    ControlCard {
        ControlRow(
            title = stringResource(R.string.core_profiles_heading),
            onClick = { expanded = !expanded },
            modifier = Modifier.semantics { stateDescription = disclosureState },
        ) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.rotate(rotation))
        }
        PartsReveal(expanded) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ProfileDescription(
                    R.string.core_profile_preset_no_prime,
                    R.string.core_profile_preset_no_prime_summary,
                )
                ProfileDescription(
                    R.string.core_profile_preset_efficiency,
                    R.string.core_profile_preset_efficiency_summary,
                )
                ProfileDescription(
                    R.string.core_profile_preset_extreme_saver,
                    R.string.core_profile_preset_extreme_saver_summary,
                )
                ProfileDescription(
                    R.string.core_profile_preset_custom,
                    R.string.core_profile_preset_custom_summary,
                )
                Text(
                    stringResource(R.string.core_profile_editor_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileDescription(title: Int, summary: Int) {
    Column {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmallEmphasized)
        Text(
            stringResource(summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CoreProfileRow(
    index: Int,
    count: Int,
    app: LaunchableApp,
    mask: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onMaskChange: (Int) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "core_profile_row_disclosure",
    )
    val disclosureState = stringResource(if (expanded) R.string.parts_expanded else R.string.parts_collapsed)
    val motion = MaterialTheme.motionScheme
    val rowBg by animateColorAsState(
        targetValue = if (mask != 0) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "core_profile_row_bg",
    )

    SegmentedSurface(
        index = index,
        count = count,
        modifier = modifier,
        containerColor = rowBg,
    ) {
        Column {
            ControlRow(
                title = app.label,
                summary = profileSummary(mask),
                onClick = { expanded = !expanded },
                modifier = Modifier.semantics { stateDescription = disclosureState },
                leading = { AppLauncherIcon(app.packageName) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnimatedVisibility(
                        visible = mask != 0,
                        enter = scaleIn(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                        exit = scaleOut(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
                    ) {
                        val badgeLabel = presetFor(mask)?.label ?: R.string.core_profile_preset_custom
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ) {
                            Text(
                                text = stringResource(badgeLabel),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMediumEmphasized,
                            )
                        }
                    }
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.rotate(rotation),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PartsReveal(expanded) {
                CoreProfileControls(
                    packageName = app.packageName,
                    mask = mask,
                    enabled = enabled,
                    onMaskChange = onMaskChange,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CoreProfileControls(
    packageName: String,
    mask: Int,
    enabled: Boolean,
    onMaskChange: (Int) -> Unit,
) {
    val haptics = rememberPartsHaptics()
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            packageName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.core_profile_presets_label),
            style = MaterialTheme.typography.labelLargeEmphasized,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CoreProfilePreset.entries.forEach { preset ->
                val selected = mask == preset.mask
                val corner by animateDpAsState(
                    targetValue = if (selected) 20.dp else 10.dp,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "core_preset_corner",
                )
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (!selected) {
                            haptics.perform(PartsHaptic.TICK)
                            onMaskChange(preset.mask)
                        }
                    },
                    enabled = enabled,
                    shape = RoundedCornerShape(corner),
                    colors = partsFilterChipColors(),
                    border = partsFilterChipBorder(enabled = enabled, selected = selected),
                    label = { Text(stringResource(preset.label)) },
                )
            }
        }
        Text(
            stringResource(R.string.core_profile_cores_label),
            style = MaterialTheme.typography.labelLargeEmphasized,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (cpu in 1..7) {
                val disabled = (mask and (1 shl cpu)) != 0
                val corner by animateDpAsState(
                    targetValue = if (disabled) 20.dp else 10.dp,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "core_chip_corner",
                )
                FilterChip(
                    selected = disabled,
                    onClick = {
                        haptics.perform(PartsHaptic.TICK)
                        val newMask = if (disabled) {
                            mask and (1 shl cpu).inv()
                        } else {
                            mask or (1 shl cpu)
                        }
                        onMaskChange(newMask)
                    },
                    enabled = enabled,
                    shape = RoundedCornerShape(corner),
                    colors = partsFilterChipColors(),
                    border = partsFilterChipBorder(enabled = enabled, selected = disabled),
                    label = { Text(stringResource(R.string.cpu_number, cpu)) },
                )
            }
        }
        Text(
            stringResource(R.string.core_profile_cluster_legend),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun profileSummary(mask: Int): String {
    if (mask == 0) return stringResource(R.string.core_profile_none)
    val count = Integer.bitCount(mask)
    return pluralStringResource(R.plurals.core_profile_disabled_cores, count, count, coreList(mask))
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
    constructor(context: Context, domain: KernelTuning.FrequencyDomain) : this(
        domain.currentFrequency(),
        KernelTuning.requestedLimit(context, domain.min),
        KernelTuning.requestedLimit(context, domain.max),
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
                FrequencyLiveState(context, domain)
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
        FrequencyLiveState(context, domain)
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
