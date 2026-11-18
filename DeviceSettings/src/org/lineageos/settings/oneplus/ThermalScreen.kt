/*
 * SPDX-FileCopyrightText: 2024-2026 Lunaris AOSP
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.settings.oneplus

import android.os.PowerManager
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException

private data class ThermalConfigState(
    val supported: Boolean = false,
    val enabled: Boolean = false,
    val thresholds: List<Int> = DeviceExtras.DEFAULT_THRESHOLDS.toList(),
    val selectedApps: Set<String> = emptySet(),
) {
    val selectedAppCount: Int get() = selectedApps.size
}

@Composable
internal fun ThermalControlContent(
    active: Boolean,
    onOpenApps: () -> Unit,
    onOpenGameMode: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { DeviceExtras.prefs(context) }
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var revision by remember { mutableIntStateOf(0) }
    val state = liveSnapshot(ThermalConfigState(), intervalMs = null, refreshKey = revision, active = active) {
        ThermalConfigState(
            supported = DeviceExtras.thermalSupported(),
            enabled = prefs.getBoolean(DeviceExtras.THERMAL_ENABLED, false),
            thresholds = DeviceExtras.thresholds(prefs).toList(),
            selectedApps = DeviceExtras.apps(prefs).toSet(),
        )
    }
    val thermalStatus = liveSnapshot(-1, intervalMs = 2_000, active = active) {
        power?.currentThermalStatus ?: -1
    }
    val action = rememberHardwareAction()

    fun updateSetting(change: () -> Boolean) {
        action.submit({
            change().also { if (it) DeviceExtrasService.refresh(context) }
        }) { revision++ }
    }

    val thermalBadge = stringResource(thermalStatusLabelRes(thermalStatus))

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        BatteryTemperatureCard(active)

        PartsNavRow(
            title = stringResource(R.string.game_mode_title),
            summary = stringResource(R.string.parts_game_mode_summary),
            icon = Icons.Rounded.SportsEsports,
            badge = thermalBadge,
            onClick = onOpenGameMode,
        )

        MasterSwitchCard(
            title = stringResource(R.string.extras_thermal_title),
            summary = stringResource(R.string.extras_thermal_summary),
            icon = R.drawable.ic_thermal_settings,
            checked = state.enabled,
            enabled = (state.supported || state.enabled) && !action.busy,
        ) { enabled ->
            action.submit({ DeviceExtras.setEnabled(context, DeviceExtras.THERMAL_ENABLED, enabled) }) {
                revision++
            }
        }

        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = state.supported && state.enabled,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                PartsNavRow(
                    title = stringResource(R.string.extras_thermal_apps),
                    summary = stringResource(R.string.parts_thermal_limiter_summary),
                    icon = Icons.Rounded.Thermostat,
                    badge = if (state.selectedAppCount > 0) {
                        pluralStringResource(
                            R.plurals.extras_apps_selected,
                            state.selectedAppCount,
                            state.selectedAppCount,
                        )
                    } else null,
                    enabled = state.enabled,
                    onClick = onOpenApps,
                )

                PartsSectionCard(
                    title = stringResource(R.string.extras_thresholds_title),
                    icon = Icons.Rounded.Thermostat,
                ) {
                    val titles = listOf(R.string.extras_warm, R.string.extras_high, R.string.extras_critical)
                    for ((index, title) in titles.withIndex()) {
                        val min = if (index == 0) DeviceExtras.MIN_THRESHOLD else state.thresholds[index - 1] + 1
                        val max = if (index == titles.lastIndex) {
                            DeviceExtras.MAX_THRESHOLD + index
                        } else {
                            minOf(DeviceExtras.MAX_THRESHOLD + index, state.thresholds[index + 1] - 1)
                        }
                        TemperatureSlider(title, state.thresholds[index], min..max, !action.busy) { value ->
                            updateSetting {
                                prefs.edit().putInt(DeviceExtras.THRESHOLD_KEYS[index], value).commit()
                            }
                        }
                    }
                    SegmentedSurface(
                        index = 0,
                        count = 1,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        enabled = !action.busy,
                        onClick = {
                            updateSetting {
                                val edit = prefs.edit()
                                DeviceExtras.THRESHOLD_KEYS.forEach { edit.remove(it) }
                                edit.commit()
                            }
                        },
                    ) {
                        ControlRow(
                            title = stringResource(R.string.extras_reset_thresholds),
                            summary = stringResource(R.string.extras_reset_thresholds_summary),
                            enabled = !action.busy,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryTemperatureCard(active: Boolean) {
    val context = LocalContext.current.applicationContext
    val temperature = liveSnapshot(DeviceExtras.UNKNOWN_TEMPERATURE, intervalMs = 1_000, active = active) {
        DeviceExtras.temperature(DeviceExtras.battery(context))
    }
    val (container, content, iconBg, iconFg) = when {
        temperature == DeviceExtras.UNKNOWN_TEMPERATURE || temperature < 380 -> listOf(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        temperature < 430 -> listOf(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            MaterialTheme.colorScheme.tertiary,
            MaterialTheme.colorScheme.onTertiary,
        )
        else -> listOf(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.onError,
        )
    }
    StatusCard(
        title = stringResource(R.string.extras_battery_temperature),
        value = if (temperature == DeviceExtras.UNKNOWN_TEMPERATURE) {
            stringResource(R.string.parts_unavailable)
        } else {
            stringResource(R.string.extras_temperature_value, temperature / 10f)
        },
        icon = R.drawable.ic_thermal_settings,
        containerColor = container,
        contentColor = content,
        iconContainerColor = iconBg,
        iconContentColor = iconFg,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TemperatureSlider(
    title: Int,
    value: Int,
    range: IntRange,
    enabled: Boolean,
    summary: Int? = null,
    onChange: (Int) -> Unit,
) {
    var pending by remember(value, range, enabled) { mutableIntStateOf(value) }
    val label = stringResource(title)
    val temperature = stringResource(R.string.extras_threshold_celsius, pending)
    PartsSliderRow(
        title = label,
        value = pending.toFloat(),
        displayValue = temperature,
        valueRange = range.first.toFloat()..maxOf(range.first + 1, range.last).toFloat(),
        steps = (range.last - range.first - 1).coerceAtLeast(0),
        enabled = enabled && range.first < range.last,
        summary = summary?.let { stringResource(it) },
        onValueChange = { pending = it.roundToInt() },
        onValueChangeFinished = { if (pending != value) onChange(pending) },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ThermalAppsScreen(active: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { DeviceExtras.prefs(context) }
    val action = rememberHardwareAction()
    var query by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var appsRevision by rememberSaveable { mutableIntStateOf(0) }
    val selectedApps = liveSnapshot<Set<String>?>(null, intervalMs = null, refreshKey = revision, active = active) {
        DeviceExtras.apps(prefs).toSet()
    }
    val selected = selectedApps.orEmpty()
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
    val pinnedConfigured = remember(selectedApps != null && apps != null) {
        if (selectedApps != null && apps != null) selected else null
    }
    val selectedCount = remember(apps, selected) {
        apps?.count { it.packageName in selected } ?: selected.size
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
        title = R.string.extras_thermal_apps,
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
                        title = stringResource(R.string.extras_thermal_apps),
                        subtitle = stringResource(R.string.parts_thermal_apps_subtitle),
                        badgeText = pluralStringResource(
                            R.plurals.extras_apps_selected,
                            selectedCount,
                            selectedCount,
                        ),
                        badgeIcon = Icons.Rounded.Thermostat,
                    )
                    BatteryTemperatureCard(active)
                    if (!apps.isNullOrEmpty()) {
                        PartsSearchBar(query, { query = it }, R.string.extras_search_apps)
                    }
                }
            }
            if (appsResult == null || (appsResult.isSuccess && selectedApps == null)) {
                item(key = "loading") {
                    PartsLoadingState(stringResource(R.string.extras_loading_apps))
                }
            } else if (appsResult.isFailure) {
                item(key = "error") {
                    PartsErrorState(
                        message = stringResource(R.string.extras_apps_load_failed),
                        actionLabel = stringResource(R.string.extras_apps_retry),
                        onRetry = { appsRevision++ },
                    )
                }
            } else if (matching.isEmpty()) {
                item(key = "empty") {
                    PartsEmptyState(
                        icon = if (apps.isNullOrEmpty()) Icons.Rounded.Apps else Icons.Rounded.SearchOff,
                        title = stringResource(
                            if (apps.isNullOrEmpty()) R.string.extras_no_apps
                            else R.string.extras_no_app_matches,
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
                    val checked = app.packageName in selected
                    Box(modifier = Modifier.animateItem()) {
                        PartsSwitchRow(
                            title = app.label,
                            summary = app.packageName,
                            checked = checked,
                            enabled = !action.busy,
                            index = index,
                            count = count,
                            leading = { AppLauncherIcon(app.packageName) },
                            uncheckedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) { enabled ->
                            action.submit({
                                val updated = DeviceExtras.apps(prefs).toMutableSet()
                                if (enabled) updated.add(app.packageName) else updated.remove(app.packageName)
                                prefs.edit().putStringSet(DeviceExtras.THERMAL_APPS, updated).commit().also {
                                    if (it) DeviceExtrasService.refresh(context)
                                }
                            }) {
                                revision++
                            }
                        }
                    }
                }
            }
        }
    }
}
