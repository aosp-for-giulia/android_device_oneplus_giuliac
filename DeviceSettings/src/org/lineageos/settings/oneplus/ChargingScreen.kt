/*
 * SPDX-FileCopyrightText: 2024-2026 Lunaris AOSP
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.oneplus

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private data class ChargingConfigState(
    val supported: Boolean = false,
    val enabled: Boolean = false,
    val profile: Int = 1,
    val rampEnabled: Boolean = false,
    val rampThresholds: List<Int> = DeviceExtras.DEFAULT_CHARGING_RAMP_THRESHOLDS.toList(),
)

private data class ChargingTelemetry(
    val wired: Boolean? = null,
    val watts: Double? = null,
    val temperature: Int = DeviceExtras.UNKNOWN_TEMPERATURE,
    val limit: String = "",
)

private val chargingProfileNames = listOf(
    R.string.extras_charging_slow,
    R.string.extras_charging_mid,
    R.string.extras_charging_balanced,
    R.string.extras_charging_fast,
)

private val chargingRampSteps = listOf(
    R.string.extras_charging_ramp_light to R.string.extras_charging_ramp_light_summary,
    R.string.extras_charging_ramp_mid to R.string.extras_charging_ramp_mid_summary,
    R.string.extras_charging_ramp_slow to R.string.extras_charging_ramp_slow_summary,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChargingSection(active: Boolean) {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { DeviceExtras.prefs(context) }
    val haptics = rememberPartsHaptics()
    var revision by remember { mutableIntStateOf(0) }
    val state = liveSnapshot(ChargingConfigState(), intervalMs = null, refreshKey = revision, active = active) {
        ChargingConfigState(
            supported = DeviceExtras.chargingSupported(),
            enabled = prefs.getBoolean(DeviceExtras.CHARGING_ENABLED, false),
            profile = DeviceExtras.chargingProfile(prefs),
            rampEnabled = DeviceExtras.isChargingRampEnabled(prefs),
            rampThresholds = DeviceExtras.chargingRampThresholds(prefs).toList(),
        )
    }
    val action = rememberHardwareAction()

    fun updateSetting(change: () -> Boolean) {
        action.submit({
            change().also { if (it) DeviceExtrasService.refresh(context) }
        }) { revision++ }
    }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        ChargingStatusCard(active, state.enabled, revision)

        MasterSwitchCard(
            title = stringResource(R.string.extras_charging_title),
            summary = stringResource(R.string.extras_charging_summary),
            icon = R.drawable.ic_charging_control,
            checked = state.enabled,
            enabled = (state.supported || state.enabled) && !action.busy,
        ) { enabled ->
            action.submit({ DeviceExtras.setEnabled(context, DeviceExtras.CHARGING_ENABLED, enabled) }) {
                revision++
            }
        }

        if (state.supported) {
            PartsSectionCard(
                title = stringResource(R.string.extras_charging_profile),
                icon = Icons.Rounded.BatteryChargingFull,
            ) {
                PartsSwitchRow(
                    title = stringResource(R.string.extras_charging_ramp_title),
                    summary = stringResource(R.string.extras_charging_ramp_summary),
                    checked = state.rampEnabled,
                    enabled = !action.busy,
                    index = 0,
                    count = 1,
                    icon = Icons.Rounded.AutoMode,
                ) { enabled ->
                    updateSetting {
                        prefs.edit().putBoolean(DeviceExtras.CHARGING_RAMP_ENABLED, enabled).commit()
                    }
                }

                val motion = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = state.rampEnabled,
                    transitionSpec = {
                        (expandVertically(motion.defaultSpatialSpec()) +
                            fadeIn(motion.defaultEffectsSpec())) togetherWith
                            (shrinkVertically(motion.fastSpatialSpec()) +
                                fadeOut(motion.fastEffectsSpec()))
                    },
                    label = "charging_mode",
                ) { ramp ->
                    if (!ramp) {
                        Column(
                            modifier = Modifier.padding(top = 6.dp).selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val profileEnabled = state.enabled && !action.busy
                            chargingProfileNames.forEachIndexed { index, label ->
                                val selected = index == state.profile
                                val key = DeviceExtras.CHARGING_PROFILES[index]
                                val interaction = remember { MutableInteractionSource() }
                                val pressed by interaction.collectIsPressedAsState()
                                val bgColor by animateColorAsState(
                                    targetValue = if (selected && state.enabled) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    animationSpec = motion.defaultEffectsSpec(),
                                    label = "charging_profile_bg",
                                )
                                val corner by animateDpAsState(
                                    targetValue = when {
                                        pressed && profileEnabled -> 14.dp
                                        selected && state.enabled -> 22.dp
                                        else -> 8.dp
                                    },
                                    animationSpec = motion.fastSpatialSpec(),
                                    label = "charging_profile_corner",
                                )
                                val shape = if (index == 0 || index == chargingProfileNames.lastIndex) {
                                    RoundedCornerShape(
                                        topStart = if (index == 0) 24.dp else corner,
                                        topEnd = if (index == 0) 24.dp else corner,
                                        bottomStart = if (index == chargingProfileNames.lastIndex) 24.dp else corner,
                                        bottomEnd = if (index == chargingProfileNames.lastIndex) 24.dp else corner,
                                    )
                                } else {
                                    RoundedCornerShape(corner)
                                }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .expressivePress(interaction, enabled = profileEnabled, scaleDown = 0.985f),
                                    shape = shape,
                                    color = bgColor,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 60.dp)
                                            .selectable(
                                                selected = selected,
                                                enabled = profileEnabled,
                                                interactionSource = interaction,
                                                indication = androidx.compose.foundation.LocalIndication.current,
                                                role = Role.RadioButton,
                                            ) {
                                                haptics.perform(PartsHaptic.CLICK)
                                                updateSetting {
                                                    prefs.edit().putString(DeviceExtras.CHARGING_PROFILE, key).commit()
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RadioButton(selected = selected, onClick = null, enabled = profileEnabled)
                                        Column(
                                            Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            val alpha = if (profileEnabled) 1f else 0.50f
                                            Text(
                                                text = stringResource(label),
                                                style = MaterialTheme.typography.titleMediumEmphasized,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                                            )
                                            Text(
                                                text = stringResource(
                                                    R.string.extras_charging_profile_temperature,
                                                    DeviceExtras.CHARGING_THRESHOLDS[index],
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.padding(top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            chargingRampSteps.forEachIndexed { index, (title, summary) ->
                                val min = if (index == 0) {
                                    DeviceExtras.MIN_CHARGING_RAMP_THRESHOLD
                                } else {
                                    state.rampThresholds[index - 1] + 1
                                }
                                val max = if (index == chargingRampSteps.lastIndex) {
                                    DeviceExtras.MAX_CHARGING_RAMP_THRESHOLD + index
                                } else {
                                    minOf(
                                        DeviceExtras.MAX_CHARGING_RAMP_THRESHOLD + index,
                                        state.rampThresholds[index + 1] - 1,
                                    )
                                }
                                TemperatureSlider(
                                    title = title,
                                    value = state.rampThresholds[index],
                                    range = min..max,
                                    enabled = !action.busy,
                                    summary = summary,
                                ) { value ->
                                    updateSetting {
                                        prefs.edit().putInt(DeviceExtras.CHARGING_RAMP_KEYS[index], value).commit()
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
                                        DeviceExtras.CHARGING_RAMP_KEYS.forEach { edit.remove(it) }
                                        edit.commit()
                                    }
                                },
                            ) {
                                ControlRow(
                                    title = stringResource(R.string.extras_reset_thresholds),
                                    summary = stringResource(R.string.extras_charging_reset_thresholds_summary),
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

            PartsReveal(state.enabled) {
                PartsInfoBanner(
                    text = "${stringResource(R.string.extras_charging_pause_title)} · " +
                        stringResource(R.string.extras_charging_pause_summary),
                )
            }
        }
    }
}

@Composable
private fun ChargingStatusCard(active: Boolean, chargingEnabled: Boolean, revision: Int) {
    val context = LocalContext.current.applicationContext
    val telemetry = liveSnapshot(ChargingTelemetry(), intervalMs = 2_000, refreshKey = revision, active = active) {
        val battery = DeviceExtras.battery(context)
        ChargingTelemetry(
            wired = battery?.let { DeviceExtras.isWired(it) },
            watts = DeviceExtras.usbInputWatts(battery),
            temperature = DeviceExtras.temperature(battery),
            limit = if (DeviceExtras.chargingSupported()) DeviceExtras.CHARGE_LIMIT.read() else "",
        )
    }
    val paused = chargingEnabled && telemetry.limit == "-1"
    val limitSummary = if (!chargingEnabled) null else when (telemetry.limit) {
        "-1" -> stringResource(R.string.extras_charging_paused)
        "3" -> stringResource(R.string.extras_charging_limit_light)
        "2" -> stringResource(R.string.extras_charging_limit_mid)
        "1" -> stringResource(R.string.extras_charging_limit_slow)
        else -> null
    }
    val tempBadge = if (telemetry.temperature == DeviceExtras.UNKNOWN_TEMPERATURE) null
    else stringResource(R.string.extras_temperature_value, telemetry.temperature / 10f)
    StatusCard(
        title = stringResource(R.string.extras_usb_input_power),
        value = telemetry.watts?.let { stringResource(R.string.extras_power_watts, it) }
            ?: stringResource(if (telemetry.wired == false) R.string.extras_usb_idle else R.string.parts_unavailable),
        summary = limitSummary,
        badge = tempBadge,
        icon = R.drawable.ic_charging_control,
        containerColor = if (paused) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        contentColor = if (paused) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
        iconContainerColor = if (paused) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        iconContentColor = if (paused) {
            MaterialTheme.colorScheme.onError
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
    )
}
