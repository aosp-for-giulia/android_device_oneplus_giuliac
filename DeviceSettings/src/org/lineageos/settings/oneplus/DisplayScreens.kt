/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus

import android.content.ContentResolver
import android.os.SystemProperties
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

private data class DisplayAutoBrightnessState(
    val enabled: Boolean = false,
    val level: Float? = null,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DisplayScreen(
    active: Boolean,
    bottomPadding: Dp,
    onOpenAutoBrightness: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberPartsHaptics()
    val action = rememberHardwareAction()
    var dcRevision by remember { mutableIntStateOf(0) }
    val dcDimming = liveSnapshot<Boolean?>(
        null, intervalMs = null, refreshKey = dcRevision, active = active, read = DcDimming::getEnabled,
    )
    val abState = liveSnapshot(
        initial = DisplayAutoBrightnessState(),
        intervalMs = 2_000,
        active = active,
    ) {
        DisplayAutoBrightnessState(
            enabled = AutoBrightness.isEnabled(context),
            level = AutoBrightness.currentLevel(context),
        )
    }
    val autoBrightnessOn = abState.enabled
    val brightnessLevel = abState.level
    var level by remember { mutableIntStateOf(Saturation.getSaved(context)) }
    var draft by remember { mutableIntStateOf(level) }
    val images = remember {
        listOf(R.drawable.image_preview1, R.drawable.image_preview2, R.drawable.image_preview3)
    }
    val pager = rememberPagerState { images.size }
    var showTitle by remember { mutableStateOf(false) }
    var scrolled by remember { mutableStateOf(false) }

    fun updateSaturation(value: Int) {
        val target = value.coerceIn(0, 200)
        draft = target
        action.submit({
            Saturation.set(context, target)
        }, onFailure = { draft = level }) { level = target }
    }

    val abBadge = if (autoBrightnessOn) {
        brightnessLevel?.let { stringResource(R.string.parts_percent, (it * 100f).roundToInt()) }
            ?: stringResource(R.string.parts_active_badge)
    } else null

    PartsPageScaffold(
        title = R.string.parts_display_labs_title,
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
                title = stringResource(R.string.parts_display_labs_title),
                subtitle = stringResource(R.string.parts_display_subtitle),
            )

            PartsSectionCard(
                title = stringResource(R.string.ab_title),
                icon = Icons.Rounded.BrightnessAuto,
            ) {
                PartsNavRow(
                    title = stringResource(R.string.ab_title),
                    summary = stringResource(
                        if (autoBrightnessOn) R.string.ab_entry_on_without_level
                        else R.string.ab_entry_summary_off,
                    ),
                    index = 0,
                    count = 1,
                    badge = abBadge,
                    onClick = onOpenAutoBrightness,
                )
            }

            PartsSectionCard(
                title = stringResource(R.string.saturation_title),
                subtitle = stringResource(R.string.saturation_summary),
                icon = Icons.Rounded.Palette,
                trailing = {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.parts_percent, draft),
                            style = MaterialTheme.typography.labelLargeEmphasized.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        )
                    }
                },
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HorizontalPager(
                            state = pager,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            pageSpacing = 12.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) { page ->
                            val pageOffset = ((pager.currentPage - page) + pager.currentPageOffsetFraction)
                                .absoluteValue.coerceIn(0f, 1f)
                            val scale = lerp(0.94f, 1f, 1f - pageOffset)
                            val alpha = lerp(0.75f, 1f, 1f - pageOffset)
                            Image(
                                painter = painterResource(images[page]),
                                contentDescription = stringResource(R.string.preview_page, page + 1, images.size),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1.8f)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        this.alpha = alpha
                                    }
                                    .clip(MaterialTheme.shapes.medium),
                                contentScale = ContentScale.Crop,
                            )
                        }
                        PreviewIndicators(images.size, pager.currentPage)
                    }
                }

                PartsSliderRow(
                    title = stringResource(R.string.saturation_title),
                    value = draft.toFloat(),
                    displayValue = stringResource(R.string.parts_percent, draft),
                    valueRange = 0f..200f,
                    enabled = !action.busy,
                    shape = groupedCardShape(first = false, last = false),
                    onValueChange = { draft = it.roundToInt() },
                    onValueChangeFinished = { updateSaturation(draft) },
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = groupedCardShape(first = false, last = false),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                haptics.perform(PartsHaptic.CLICK)
                                updateSaturation(level - 5)
                            },
                            enabled = !action.busy && level > 0,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.saturation_decrease))
                        }
                        FilledTonalButton(
                            onClick = {
                                haptics.perform(PartsHaptic.CLICK)
                                updateSaturation(Saturation.DEFAULT)
                            },
                            enabled = !action.busy && level != Saturation.DEFAULT,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.parts_reset_button))
                        }
                        OutlinedButton(
                            onClick = {
                                haptics.perform(PartsHaptic.CLICK)
                                updateSaturation(level + 5)
                            },
                            enabled = !action.busy && level < 200,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.saturation_increase))
                        }
                    }
                }

                PartsNavRow(
                    title = stringResource(R.string.saturation_tile_add),
                    index = 2,
                    count = 3,
                    iconDrawable = R.drawable.ic_saturation_tile,
                    onClick = {
                        requestAddQuickSettingsTile(
                            context = context,
                            serviceClass = SaturationTileService::class.java,
                            labelRes = R.string.saturation_title,
                            iconRes = R.drawable.ic_saturation_tile,
                        )
                    },
                )
            }

            Ltpo.Controls(active, action)

            ScreenOffBrightnessControls(action = action, dcDimming = dcDimming) { enabled ->
                action.submit({ DcDimming.apply(context, enabled) }) { dcRevision++ }
            }
        }
    }
}

private const val AOD_LIGHT_MODE = "persist.sys.oplus.aod_light_mode"
private val aodModes = listOf("auto", "low", "high")

internal object PulseBrightness {
    // SystemUI maps 1..255 to 0..1. Round the 90% ceiling down to reserve the full 10%.
    private const val MAX_LEVEL = 1 + 254 * 90 / 100

    // Show the minimum for an unset level without overriding SystemUI's doze fallback.
    fun percent(level: Int): Int =
        ((level - 1) * 100f / (MAX_LEVEL - 1)).roundToInt().coerceIn(1, 100)

    fun level(percent: Int): Int =
        1 + (percent.coerceIn(1, 100) * (MAX_LEVEL - 1) / 100f).roundToInt()

    @JvmStatic
    fun capSavedLevel(resolver: ContentResolver) {
        if (Settings.System.getInt(resolver, Settings.System.PULSE_BRIGHTNESS, 0) > MAX_LEVEL) {
            Settings.System.putInt(resolver, Settings.System.PULSE_BRIGHTNESS, MAX_LEVEL)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScreenOffBrightnessControls(
    action: HardwareAction,
    dcDimming: Boolean?,
    onDcDimmingChange: (Boolean) -> Unit,
) {
    val resolver = LocalContext.current.contentResolver
    val aodLabels = stringArrayResource(R.array.aod_light_modes)
    var aodIndex by remember { mutableIntStateOf(0) }
    var pulseSaved by remember { mutableIntStateOf(1) }
    var pulseDraft by remember { mutableIntStateOf(pulseSaved) }

    LifecycleResumeEffect(Unit) {
        val mode = SystemProperties.get(AOD_LIGHT_MODE, "auto")
        aodIndex = aodModes.indexOf(mode).coerceAtLeast(0)
        val brightness = Settings.System.getInt(resolver, Settings.System.PULSE_BRIGHTNESS, 0)
        pulseSaved = PulseBrightness.percent(brightness)
        pulseDraft = pulseSaved
        onPauseOrDispose {}
    }

    val pulseLabel = stringResource(R.string.parts_percent, pulseDraft)

    PartsSectionCard(
        title = stringResource(R.string.parts_ambient_flicker_title),
        subtitle = stringResource(R.string.parts_ambient_flicker_subtitle),
        icon = Icons.Rounded.BrightnessMedium,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = groupedCardShape(first = true, last = false),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.aod_brightness_title),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                )
                PartsInlineSelector(
                    options = aodModes.indices.map { it to aodLabels[it] },
                    selected = aodIndex,
                    enabled = !action.busy,
                ) { target ->
                    val previous = aodIndex
                    aodIndex = target
                    action.submit({
                        SystemProperties.set(AOD_LIGHT_MODE, aodModes[target])
                        SystemProperties.get(AOD_LIGHT_MODE) == aodModes[target]
                    }, onFailure = { aodIndex = previous })
                }
            }
        }

        PartsSliderRow(
            title = stringResource(R.string.ambient_pulse_brightness_title),
            value = pulseDraft.toFloat(),
            displayValue = pulseLabel,
            valueRange = 1f..100f,
            enabled = !action.busy,
            shape = groupedCardShape(first = false, last = false),
            onValueChange = { pulseDraft = it.roundToInt() },
            onValueChangeFinished = {
                val target = pulseDraft
                if (target != pulseSaved) {
                    action.submit({
                        val brightness = PulseBrightness.level(target)
                        Settings.System.putInt(resolver, Settings.System.PULSE_BRIGHTNESS, brightness)
                    }, onFailure = { pulseDraft = pulseSaved }) {
                        pulseSaved = target
                        pulseDraft = target
                    }
                }
            },
        )

        PartsSwitchRow(
            title = stringResource(R.string.dc_dimming_title),
            summary = stringResource(
                if (dcDimming == null) R.string.dc_dimming_unavailable else R.string.dc_dimming_summary,
            ),
            checked = dcDimming == true,
            enabled = dcDimming != null && !action.busy,
            index = 2,
            count = 3,
            icon = Icons.Rounded.Tune,
            onChange = onDcDimmingChange,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PreviewIndicators(count: Int, current: Int) {
    val motion = MaterialTheme.motionScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        repeat(count) { page ->
            val width by animateDpAsState(
                targetValue = if (page == current) 22.dp else 6.dp,
                animationSpec = motion.fastSpatialSpec(),
                label = "preview_indicator_width",
            )
            val color by animateColorAsState(
                targetValue = if (page == current) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                animationSpec = motion.fastEffectsSpec(),
                label = "preview_indicator_color",
            )
            Box(Modifier.width(width).height(6.dp).background(color, CircleShape))
        }
    }
}
