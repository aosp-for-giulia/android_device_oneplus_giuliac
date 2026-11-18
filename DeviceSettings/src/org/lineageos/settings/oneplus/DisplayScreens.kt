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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DisplayScreen(
    active: Boolean,
    bottomPadding: Dp,
) {
    val context = LocalContext.current
    val haptics = rememberPartsHaptics()
    val action = rememberHardwareAction()
    var dcRevision by remember { mutableIntStateOf(0) }
    val dcDimming = liveSnapshot<Boolean?>(
        null, intervalMs = null, refreshKey = dcRevision, active = active, read = DcDimming::getEnabled,
    )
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

            ScreenOffBrightnessControls(action = action, dcDimming = dcDimming) { enabled ->
                action.submit({ DcDimming.apply(context, enabled) }) { dcRevision++ }
            }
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
    PartsSectionCard(
        title = stringResource(R.string.dc_dimming_title),
        icon = Icons.Rounded.Tune,
    ) {
        PartsSwitchRow(
            title = stringResource(R.string.dc_dimming_title),
            summary = stringResource(
                if (dcDimming == null) R.string.dc_dimming_unavailable else R.string.dc_dimming_summary,
            ),
            checked = dcDimming == true,
            enabled = dcDimming != null && !action.busy,
            index = 0,
            count = 1,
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
