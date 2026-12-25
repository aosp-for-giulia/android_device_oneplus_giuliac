/*
 * Copyright (C) 2026 The LineageOS Project
 *           (C) 2026 zylhdrXP
 *           (C) 2026 Lunaris AOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.settings.oneplus

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private data class HomeHardwareSnapshot(
    val temperature: Int = DeviceExtras.UNKNOWN_TEMPERATURE,
    val onlineCores: Int = 8,
    val coreLevels: List<Float> = List(8) { 0.5f },
    val gpuUsage: Int? = null,
    val thermalStatus: Int = PowerManager.THERMAL_STATUS_NONE,
    val otgEnabled: Boolean? = null,
    val thermalSupported: Boolean = false,
    val thermalEnabled: Boolean = false,
    val thermalAppCount: Int = 0,
    val chargingSupported: Boolean = false,
    val chargingEnabled: Boolean = false,
    val chargingWatts: Double? = null,
    val coreProfileCount: Int = 0,
    val coreProfilesEnabled: Boolean = true,
    val autoBrightnessOn: Boolean = false,
    val brightnessLevel: Float? = null,
)

private fun readHomeSnapshot(context: Context): HomeHardwareSnapshot {
    val battery = DeviceExtras.battery(context)
    val extrasPrefs = DeviceExtras.prefs(context)
    val corePrefs = CoreProfiles.prefs(context)
    val domainRatios = KernelTuning.CPU_DOMAINS.map { domain ->
        val cur = KernelTuning.number(domain.currentFrequency())
        val freqs = domain.frequencies()
        val minF = KernelTuning.number(freqs.firstOrNull().orEmpty())
        val maxF = KernelTuning.number(freqs.lastOrNull().orEmpty())
        if (cur > 0 && maxF > minF && minF > 0) {
            (0.28f + 0.72f * ((cur - minF).toFloat() / (maxF - minF).toFloat())).coerceIn(0.28f, 1f)
        } else {
            0.55f
        }
    }
    var onlineCount = 0
    val levels = List(8) { cpu ->
        val online = cpu == 0 || KernelTuning.core(cpu).read() == "1"
        if (online) onlineCount++
        val domainIndex = when {
            cpu <= 1 -> 0
            cpu <= 4 -> 1
            cpu <= 6 -> 2
            else -> 3
        }
        if (online) domainRatios.getOrElse(domainIndex) { 0.5f } else 0f
    }
    val gpuUtil = KernelTuning.read(KernelTuning.GPU + "gpu_busy_percentage")
        .removeSuffix("%")
        .trim()
        .toIntOrNull()
        ?.takeIf { it in 0..100 }
    val power = context.getSystemService(PowerManager::class.java)
    return HomeHardwareSnapshot(
        temperature = DeviceExtras.temperature(battery),
        onlineCores = onlineCount,
        coreLevels = levels,
        gpuUsage = gpuUtil,
        thermalStatus = power?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE,
        otgEnabled = DeviceExtras.otgEnabled(),
        thermalSupported = DeviceExtras.thermalSupported(),
        thermalEnabled = extrasPrefs.getBoolean(DeviceExtras.THERMAL_ENABLED, false),
        thermalAppCount = DeviceExtras.apps(extrasPrefs).size,
        chargingSupported = DeviceExtras.chargingSupported(),
        chargingEnabled = extrasPrefs.getBoolean(DeviceExtras.CHARGING_ENABLED, false),
        chargingWatts = DeviceExtras.usbInputWatts(battery),
        coreProfileCount = CoreProfiles.profiles(corePrefs).size,
        coreProfilesEnabled = CoreProfiles.isEnabled(corePrefs),
        autoBrightnessOn = AutoBrightness.isEnabled(context),
        brightnessLevel = AutoBrightness.currentLevel(context),
    )
}

@Composable
internal fun PartsHomeScreen(
    active: Boolean,
    bottomPadding: Dp,
    onNavigatePage: (PartsPage) -> Unit,
    onNavigateSection: (PartsSection) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val action = rememberHardwareAction()
    var revision by remember { mutableIntStateOf(0) }
    val snapshot = liveSnapshot(
        initial = HomeHardwareSnapshot(),
        intervalMs = 2_000,
        refreshKey = revision,
        active = active,
    ) {
        readHomeSnapshot(context)
    }
    val listState = rememberLazyListState()
    val showTitle by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8 }
    }

    PartsPageScaffold(
        title = R.string.device_settings_title,
        showTitle = showTitle,
        scrolled = isScrolled,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).partsContentWidth(),
            state = listState,
            contentPadding = PaddingValues(
                start = 20.dp,
                top = 8.dp,
                end = 20.dp,
                bottom = 16.dp + bottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(key = "heading") {
                PartsPageHeading(
                    title = stringResource(R.string.device_settings_title),
                    subtitle = stringResource(R.string.device_settings_summary),
                )
            }

            item(key = "hero") {
                OnePlusDeviceHeroCard(
                    snapshot = snapshot,
                    onClick = { onNavigateSection(PartsSection.PERFORMANCE) },
                )
            }

            item(key = "quick_controls") {
                PartsSectionCard(
                    title = stringResource(R.string.parts_quick_controls_title),
                    subtitle = stringResource(R.string.parts_quick_controls_subtitle),
                    icon = Icons.Rounded.Tune,
                ) {
                    val otgChecked = snapshot.otgEnabled == true
                    PartsSwitchRow(
                        title = stringResource(R.string.extras_otg_title),
                        summary = stringResource(
                            when (snapshot.otgEnabled) {
                                true -> R.string.extras_otg_active_summary
                                false -> R.string.extras_otg_summary
                                null -> R.string.parts_unavailable
                            },
                        ),
                        checked = otgChecked,
                        enabled = snapshot.otgEnabled != null && !action.busy,
                        index = 0,
                        count = 3,
                        icon = Icons.Rounded.Usb,
                    ) { enabled ->
                        action.submit({ DeviceExtras.setOtg(context, enabled) }) { revision++ }
                    }

                    val thermalTemp = if (snapshot.temperature != DeviceExtras.UNKNOWN_TEMPERATURE) {
                        stringResource(R.string.extras_temperature_value, snapshot.temperature / 10f)
                    } else null
                    PartsSwitchRow(
                        title = stringResource(R.string.extras_thermal_title),
                        summary = stringResource(R.string.extras_thermal_summary),
                        checked = snapshot.thermalEnabled,
                        enabled = (snapshot.thermalSupported || snapshot.thermalEnabled) && !action.busy,
                        index = 1,
                        count = 3,
                        icon = Icons.Rounded.Thermostat,
                        badgeText = thermalTemp,
                    ) { enabled ->
                        action.submit({
                            DeviceExtras.setEnabled(context, DeviceExtras.THERMAL_ENABLED, enabled)
                        }) { revision++ }
                    }

                    val wattsBadge = snapshot.chargingWatts?.let {
                        stringResource(R.string.extras_power_watts, it)
                    }
                    PartsSwitchRow(
                        title = stringResource(R.string.extras_charging_title),
                        summary = stringResource(R.string.extras_charging_summary),
                        checked = snapshot.chargingEnabled,
                        enabled = (snapshot.chargingSupported || snapshot.chargingEnabled) && !action.busy,
                        index = 2,
                        count = 3,
                        icon = Icons.Rounded.BatteryChargingFull,
                        badgeText = wattsBadge,
                    ) { enabled ->
                        action.submit({
                            DeviceExtras.setEnabled(context, DeviceExtras.CHARGING_ENABLED, enabled)
                        }) { revision++ }
                    }
                }
            }

            item(key = "features_modes") {
                val autoBrightnessOn = snapshot.autoBrightnessOn
                val brightnessLevel = snapshot.brightnessLevel
                val thermalBadge = stringResource(
                    thermalStatusLabelRes(snapshot.thermalStatus, fallback = R.string.thermal_none),
                )
                val coreBadge = when {
                    !snapshot.coreProfilesEnabled -> stringResource(R.string.core_profiles_status_paused)
                    snapshot.coreProfileCount == 0 -> null
                    else -> pluralStringResource(
                        R.plurals.core_profiles_configured,
                        snapshot.coreProfileCount,
                        snapshot.coreProfileCount,
                    )
                }
                val thermalAppsBadge = if (snapshot.thermalAppCount > 0) {
                    pluralStringResource(
                        R.plurals.extras_apps_selected,
                        snapshot.thermalAppCount,
                        snapshot.thermalAppCount,
                    )
                } else null
                val abBadge = if (autoBrightnessOn) {
                    brightnessLevel?.let { stringResource(R.string.parts_percent, (it * 100f).roundToInt()) }
                        ?: stringResource(R.string.parts_active_badge)
                } else null

                PartsSectionCard(
                    title = stringResource(R.string.parts_features_modes_title),
                    subtitle = stringResource(R.string.parts_features_modes_subtitle),
                    icon = Icons.Rounded.Apps,
                ) {
                    val showThermalApps = snapshot.thermalSupported && snapshot.thermalEnabled
                    val rowCount = if (showThermalApps) 4 else 3
                    PartsNavRow(
                        title = stringResource(R.string.game_mode_title),
                        summary = stringResource(R.string.parts_game_mode_summary),
                        index = 0,
                        count = rowCount,
                        icon = Icons.Rounded.SportsEsports,
                        badge = thermalBadge,
                        onClick = { onNavigatePage(PartsPage.GAME) },
                    )
                    PartsNavRow(
                        title = stringResource(R.string.core_control_profiles_title),
                        summary = stringResource(R.string.core_control_profiles_summary),
                        index = 1,
                        count = rowCount,
                        icon = Icons.Rounded.Memory,
                        badge = coreBadge,
                        onClick = { onNavigatePage(PartsPage.CORE_APPS) },
                    )
                    if (showThermalApps) {
                        PartsNavRow(
                            title = stringResource(R.string.extras_thermal_apps),
                            summary = stringResource(R.string.parts_thermal_limiter_summary),
                            index = 2,
                            count = rowCount,
                            icon = Icons.Rounded.Thermostat,
                            badge = thermalAppsBadge,
                            onClick = { onNavigatePage(PartsPage.THERMAL_APPS) },
                        )
                    }
                    PartsNavRow(
                        title = stringResource(R.string.ab_title),
                        summary = if (autoBrightnessOn) {
                            brightnessLevel?.let {
                                stringResource(R.string.ab_entry_summary_on, (it * 100f).roundToInt())
                            } ?: stringResource(R.string.ab_entry_on_without_level)
                        } else {
                            stringResource(R.string.ab_entry_summary_off)
                        },
                        index = rowCount - 1,
                        count = rowCount,
                        icon = Icons.Rounded.BrightnessAuto,
                        badge = abBadge,
                        onClick = { onNavigatePage(PartsPage.AUTO_BRIGHTNESS) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun OnePlusDeviceHeroCard(
    snapshot: HomeHardwareSnapshot,
    onClick: () -> Unit,
) {
    val haptics = rememberPartsHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val motion = MaterialTheme.motionScheme

    Surface(
        onClick = {
            haptics.perform(PartsHaptic.CLICK)
            onClick()
        },
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .expressivePress(interactionSource = interactionSource, scaleDown = 0.98f),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1.45f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = stringResource(R.string.parts_device_name),
                            style = MaterialTheme.typography.headlineMediumEmphasized,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = stringResource(R.string.parts_device_chip),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                        )
                    }
                    AnimatedCoreVisualizer(
                        coreLevels = snapshot.coreLevels,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp),
                        barColor = MaterialTheme.colorScheme.primary,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                    )
                }
                Image(
                    painter = painterResource(R.drawable.oneplus_ace_5),
                    contentDescription = null,
                    modifier = Modifier
                        .weight(0.9f)
                        .height(132.dp),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (snapshot.temperature != DeviceExtras.UNKNOWN_TEMPERATURE) {
                    HeroTelemetryChip(
                        icon = Icons.Rounded.Thermostat,
                        text = stringResource(R.string.extras_temperature_value, snapshot.temperature / 10f),
                    )
                }
                AnimatedContent(
                    targetState = snapshot.onlineCores,
                    transitionSpec = {
                        fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                    },
                    label = "hero_cores_badge",
                ) { count ->
                    HeroTelemetryChip(
                        icon = Icons.Rounded.Memory,
                        text = stringResource(R.string.parts_hero_cores_badge, count, 8),
                    )
                }
                if (snapshot.gpuUsage != null) {
                    HeroTelemetryChip(
                        icon = Icons.Rounded.Speed,
                        text = stringResource(R.string.parts_hero_gpu_badge, snapshot.gpuUsage),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroTelemetryChip(
    icon: ImageVector,
    text: String,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMediumEmphasized.copy(
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun ConnectivitySection(melody: MelodySnapshot?) {
    val context = LocalContext.current
    val initialMelodyAvailable = remember(context) { resolveMelodyActivity(context) != null }
    val melodyAvailable = melody?.melodyAvailable ?: initialMelodyAvailable
    val earbuds = melody?.earbuds.orEmpty()
    val tileRows = if (melodyAvailable) 1 else 0
    val totalRows = earbuds.size + tileRows + 1
    PartsSectionCard(
        title = stringResource(R.string.parts_connectivity_title),
        subtitle = stringResource(R.string.parts_connectivity_subtitle),
        icon = Icons.Rounded.Devices,
    ) {
        AnimatedVisibility(
            visible = earbuds.isNotEmpty(),
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                earbuds.forEachIndexed { index, device ->
                    EarbudSettingsRow(device, index, totalRows)
                }
            }
        }
        if (melodyAvailable) {
            PartsNavRow(
                title = stringResource(R.string.earbud_tile_add),
                summary = stringResource(R.string.earbud_tile_add_summary),
                index = earbuds.size,
                count = totalRows,
                iconDrawable = R.drawable.ic_earbuds,
                onClick = {
                    requestAddQuickSettingsTile(
                        context = context,
                        serviceClass = EarbudTileService::class.java,
                        labelRes = R.string.parts_earbud_settings,
                        iconRes = R.drawable.ic_earbuds,
                    )
                },
            )
        }
        PartsNavRow(
            title = stringResource(R.string.parts_ai_service_title),
            summary = stringResource(R.string.parts_ai_service_summary),
            index = totalRows - 1,
            count = totalRows,
            icon = Icons.Rounded.AutoAwesome,
            onClick = {
                val intent = Intent("com.oplus.setting.ai.action.SETTING_ENTRANCE")
                    .setClassName("com.oplus.aiunit", "com.oplus.aiunit.settings.AIUnitSettingsActivity")
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, R.string.parts_ai_service_unavailable, Toast.LENGTH_SHORT).show()
                } catch (_: SecurityException) {
                    Toast.makeText(context, R.string.parts_ai_service_unavailable, Toast.LENGTH_SHORT).show()
                }
            },
        )
    }
}
