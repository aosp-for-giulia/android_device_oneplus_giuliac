/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.settings.oneplus

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp

@Composable
internal fun PartsUtilitiesScreen(
    active: Boolean,
    bottomPadding: Dp,
) {
    val context = LocalContext.current.applicationContext
    val action = rememberHardwareAction()
    var revision by remember { mutableIntStateOf(0) }
    val otgEnabled = liveSnapshot<Boolean?>(
        initial = null,
        intervalMs = 2_000,
        refreshKey = revision,
        active = active,
    ) { DeviceExtras.otgEnabled() }
    val melody = rememberMelodySnapshot(active)
    var showTitle by remember { mutableStateOf(false) }
    var scrolled by remember { mutableStateOf(false) }

    PartsPageScaffold(
        title = R.string.parts_utilities_title,
        showTitle = showTitle,
        scrolled = scrolled,
    ) { padding ->
        ScrollControls(
            padding = padding,
            bottomPadding = bottomPadding,
            onScrollChanged = { titleVisible, isScrolled ->
                showTitle = titleVisible
                scrolled = isScrolled
            },
        ) {
            PartsPageHeading(
                title = stringResource(R.string.parts_utilities_title),
                subtitle = stringResource(R.string.parts_utilities_subtitle),
            )

            ChargingSection(active = active)

            PartsSectionCard(
                title = stringResource(R.string.extras_otg_title),
                icon = Icons.Rounded.Usb,
            ) {
                PartsSwitchRow(
                    title = stringResource(R.string.extras_otg_title),
                    summary = stringResource(
                        when (otgEnabled) {
                            true -> R.string.extras_otg_active_summary
                            false -> R.string.extras_otg_summary
                            null -> R.string.parts_unavailable
                        },
                    ),
                    checked = otgEnabled == true,
                    enabled = otgEnabled != null && !action.busy,
                    index = 0,
                    count = 1,
                    iconDrawable = R.drawable.ic_otg_mode,
                ) { enabled ->
                    action.submit({ DeviceExtras.setOtg(context, enabled) }) { revision++ }
                }
            }

            ConnectivitySection(melody = melody)

            ClearSpeakerSection(active = active)
        }
    }
}
