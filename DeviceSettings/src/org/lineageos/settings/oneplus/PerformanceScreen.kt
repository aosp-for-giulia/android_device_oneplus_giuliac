/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package org.lineageos.settings.oneplus

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private enum class PerformanceSection(val labelRes: Int, val icon: ImageVector) {
    CPU(R.string.parts_perf_tab_cpu, Icons.Rounded.Memory),
    GPU(R.string.parts_perf_tab_gpu, Icons.Rounded.Speed),
    CORES(R.string.parts_perf_tab_cores, Icons.Rounded.DeveloperBoard),
    THERMAL(R.string.parts_perf_tab_thermal, Icons.Rounded.Thermostat),
}

private data class PerfBadgeState(
    val onlineCores: Int = 8,
    val temperature: Int = DeviceExtras.UNKNOWN_TEMPERATURE,
)

@Composable
internal fun PartsPerformanceScreen(
    active: Boolean,
    bottomPadding: Dp,
    onNavigatePage: (PartsPage) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    var subSection by rememberSaveable { mutableStateOf(PerformanceSection.CPU) }
    val scrollState = rememberScrollState()
    val showTitle by remember { derivedStateOf { scrollState.value > 72 } }
    val isScrolled by remember { derivedStateOf { scrollState.value > 8 } }

    val badge = liveSnapshot(
        initial = PerfBadgeState(),
        intervalMs = 2_000,
        active = active,
    ) {
        var online = 0
        for (cpu in 0..7) {
            if (cpu == 0 || KernelTuning.core(cpu).read() == "1") online++
        }
        val temp = DeviceExtras.temperature(DeviceExtras.battery(context))
        PerfBadgeState(online, temp)
    }

    val badgeText = if (badge.temperature != DeviceExtras.UNKNOWN_TEMPERATURE) {
        "${stringResource(R.string.parts_hero_cores_badge, badge.onlineCores, 8)} · " +
            stringResource(R.string.extras_temperature_value, badge.temperature / 10f)
    } else {
        stringResource(R.string.parts_hero_cores_badge, badge.onlineCores, 8)
    }

    PartsPageScaffold(
        title = R.string.parts_performance,
        showTitle = showTitle,
        scrolled = isScrolled,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .partsContentWidth()
                .padding(
                    start = 20.dp,
                    top = 8.dp,
                    end = 20.dp,
                    bottom = 16.dp + bottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            PartsPageHeading(
                title = stringResource(R.string.parts_performance),
                subtitle = stringResource(R.string.parts_performance_subtitle),
                badgeText = badgeText,
                badgeIcon = Icons.Rounded.Speed,
            )

            PerformanceSectionSwitcher(
                current = subSection,
                onSelect = { subSection = it },
            )

            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = subSection,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    val sign = if (forward) 1 else -1
                    (
                        slideInHorizontally(motion.defaultSpatialSpec()) { sign * it / 8 } +
                            fadeIn(motion.defaultEffectsSpec())
                        ) togetherWith (
                        slideOutHorizontally(motion.fastSpatialSpec()) { -sign * it / 8 } +
                            fadeOut(motion.fastEffectsSpec())
                        )
                },
                label = "performance_sub_section",
            ) { target ->
                when (target) {
                    PerformanceSection.CPU -> CpuFrequencyContent(
                        active = active && subSection == PerformanceSection.CPU,
                    )
                    PerformanceSection.GPU -> GpuFrequencyContent(
                        active = active && subSection == PerformanceSection.GPU,
                    )
                    PerformanceSection.CORES -> CoreControlContent(
                        active = active && subSection == PerformanceSection.CORES,
                        onOpenProfiles = { onNavigatePage(PartsPage.CORE_APPS) },
                    )
                    PerformanceSection.THERMAL -> ThermalControlContent(
                        active = active && subSection == PerformanceSection.THERMAL,
                        onOpenApps = { onNavigatePage(PartsPage.THERMAL_APPS) },
                        onOpenGameMode = { onNavigatePage(PartsPage.GAME) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PerformanceSectionSwitcher(
    current: PerformanceSection,
    onSelect: (PerformanceSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberPartsHaptics()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PerformanceSection.entries.forEach { section ->
                val selected = current == section
                PerformanceSwitcherPill(
                    title = stringResource(section.labelRes),
                    icon = section.icon,
                    selected = selected,
                    onClick = {
                        if (!selected) {
                            haptics.perform(PartsHaptic.CLICK)
                            onSelect(section)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PerformanceSwitcherPill(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = when {
            pressed -> 12.dp
            selected -> 24.dp
            else -> 16.dp
        },
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "perf_pill_corner",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "perf_pill_bg",
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "perf_pill_fg",
    )

    Surface(
        selected = selected,
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .height(46.dp)
            .expressivePress(interactionSource, scaleDown = 0.96f)
            .semantics { role = Role.Tab },
        shape = RoundedCornerShape(corner),
        color = bgColor,
        contentColor = fgColor,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = title,
                style = if (selected) {
                    MaterialTheme.typography.labelMediumEmphasized
                } else {
                    MaterialTheme.typography.labelMedium
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
