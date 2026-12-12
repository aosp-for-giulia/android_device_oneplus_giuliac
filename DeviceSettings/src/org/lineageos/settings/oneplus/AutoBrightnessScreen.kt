/*
 * SPDX-FileCopyrightText: 2026 The PenguinOS Project
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.oneplus

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AutoBrightnessScreen(active: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val action = rememberHardwareAction()
    var autoOn by remember { mutableStateOf(AutoBrightness.isEnabled(context)) }
    var savedCurve by remember { mutableStateOf(AutoBrightness.curve(context)) }
    var draftCurve by remember { mutableStateOf(savedCurve) }
    var savedMemory by remember { mutableIntStateOf(AutoBrightness.memoryMinutes(context)) }
    var draftMemory by remember { mutableIntStateOf(savedMemory) }
    val base by produceState<Pair<FloatArray, FloatArray>?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) { AutoBrightness.defaultCurve(context) }
    }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }

    val lux = rememberAmbientLux(context, active && (autoOn || base != null))

    LifecycleResumeEffect(Unit) {
        autoOn = AutoBrightness.isEnabled(context)
        savedCurve = AutoBrightness.curve(context)
        draftCurve = savedCurve
        savedMemory = AutoBrightness.memoryMinutes(context)
        draftMemory = savedMemory
        onPauseOrDispose {}
    }

    fun commitCurve(target: AutoBrightness.Curve) {
        draftCurve = target
        action.submit({ AutoBrightness.setCurve(context, target) }, onFailure = { draftCurve = savedCurve }) {
            savedCurve = target
        }
    }

    var showTitle by remember { mutableStateOf(false) }
    var scrolled by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            PartsTopAppBar(
                title = stringResource(R.string.ab_title),
                showTitle = showTitle,
                scrolled = scrolled,
                navigationIcon = { PartsBackButton(onBack) },
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) { padding ->
        ScrollControls(
            padding = padding,
            onScrollChanged = { titleVisible, isScrolled ->
                showTitle = titleVisible
                scrolled = isScrolled
            },
        ) {
            PartsPageHeading(
                title = stringResource(R.string.ab_title),
                subtitle = stringResource(R.string.parts_ab_subtitle),
                badgeText = if (lux >= 0f) "${formatLux(lux)} lux" else null,
                badgeIcon = Icons.Rounded.BrightnessAuto,
            )

            AutoBrightnessHeroCard(active = active, autoOn = autoOn, lux = lux)

            MasterSwitchCard(
                title = stringResource(R.string.ab_enable_title),
                summary = stringResource(R.string.ab_enable_summary),
                icon = R.drawable.ic_auto_brightness,
                checked = autoOn,
                enabled = !action.busy,
            ) { enabled ->
                action.submit({ AutoBrightness.setEnabled(context, enabled) }) {
                    autoOn = enabled
                }
            }

            PartsSectionCard(
                title = stringResource(R.string.ab_curve_title),
                icon = Icons.AutoMirrored.Rounded.ShowChart,
            ) {
                val baseCurve = base
                val tunedCurve = remember(baseCurve, draftCurve) {
                    baseCurve?.let { AutoBrightness.scaledCurve(it, draftCurve) }
                }
                if (baseCurve != null && tunedCurve != null) {
                    SegmentedSurface(
                        index = 0,
                        count = 4,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            LiveCurvePreview(
                                lux = lux,
                                base = baseCurve,
                                tuned = tunedCurve,
                            )
                            val presets = remember {
                                listOf(
                                    AutoBrightness.CurvePreset.DIMMER to R.string.ab_curve_dimmer,
                                    AutoBrightness.CurvePreset.STOCK to R.string.ab_curve_stock,
                                    AutoBrightness.CurvePreset.BRIGHTER to R.string.ab_curve_brighter,
                                )
                            }
                            PartsInlineSelector<AutoBrightness.CurvePreset?>(
                                options = presets.map { (preset, label) -> preset to stringResource(label) },
                                selected = AutoBrightness.CurvePreset.entries.firstOrNull { it.curve == draftCurve },
                                enabled = !action.busy,
                            ) { preset ->
                                if (preset != null && preset.curve != savedCurve) commitCurve(preset.curve)
                            }
                        }
                    }
                }

                CurveRangeSliderRow(
                    shape = groupedCardShape(first = base == null, last = false),
                    title = stringResource(R.string.ab_curve_dark),
                    summary = stringResource(R.string.ab_curve_dark_summary),
                    value = draftCurve.dark,
                    enabled = !action.busy,
                    onDraft = { draftCurve = draftCurve.copy(dark = it) },
                    onCommit = { commitCurve(draftCurve) },
                )
                CurveRangeSliderRow(
                    shape = groupedCardShape(first = false, last = false),
                    title = stringResource(R.string.ab_curve_indoor),
                    summary = stringResource(R.string.ab_curve_indoor_summary),
                    value = draftCurve.indoor,
                    enabled = !action.busy,
                    onDraft = { draftCurve = draftCurve.copy(indoor = it) },
                    onCommit = { commitCurve(draftCurve) },
                )
                CurveRangeSliderRow(
                    shape = groupedCardShape(first = false, last = true),
                    title = stringResource(R.string.ab_curve_outdoor),
                    summary = stringResource(R.string.ab_curve_outdoor_summary),
                    value = draftCurve.outdoor,
                    enabled = !action.busy,
                    onDraft = { draftCurve = draftCurve.copy(outdoor = it) },
                    onCommit = { commitCurve(draftCurve) },
                )
            }

            PartsSectionCard(
                title = stringResource(R.string.ab_learning_title),
                icon = Icons.Rounded.History,
            ) {
                val memoryLabel = stringResource(R.string.ab_minutes_value, draftMemory)
                val memoryTitle = stringResource(R.string.ab_memory)
                val memorySummary = stringResource(
                    R.string.ab_memory_summary,
                    AutoBrightness.STOCK_MEMORY_MINUTES,
                )
                PartsSliderRow(
                    title = memoryTitle,
                    value = draftMemory.toFloat(),
                    displayValue = memoryLabel,
                    valueRange = AutoBrightness.MEMORY_RANGE.first.toFloat()..
                        AutoBrightness.MEMORY_RANGE.last.toFloat(),
                    enabled = !action.busy,
                    summary = memorySummary,
                    shape = groupedCardShape(first = true, last = false),
                    onValueChange = { draftMemory = it.roundToInt() },
                    onValueChangeFinished = {
                        val target = draftMemory
                        if (target != savedMemory) {
                            action.submit(
                                { AutoBrightness.setMemoryMinutes(context, target) },
                                onFailure = { draftMemory = savedMemory },
                            ) { savedMemory = target }
                        }
                    },
                )
                SegmentedSurface(
                    index = 1,
                    count = 3,
                    enabled = !action.busy,
                    onClick = {
                        action.submit({ AutoBrightness.forgetAdjustments(context) }) {
                            Toast.makeText(context, R.string.ab_forget_done, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    ControlRow(
                        title = stringResource(R.string.ab_forget),
                        summary = stringResource(R.string.ab_forget_summary),
                        enabled = !action.busy,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                SegmentedSurface(
                    index = 2,
                    count = 3,
                    enabled = !action.busy,
                    onClick = { showResetDialog = true },
                ) {
                    ControlRow(
                        title = stringResource(R.string.ab_reset),
                        summary = stringResource(R.string.ab_reset_summary),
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

    if (showResetDialog) {
        PartsConfirmDialog(
            title = stringResource(R.string.ab_reset),
            message = stringResource(R.string.ab_reset_summary),
            confirmLabel = stringResource(R.string.parts_reset_button),
            dismissLabel = stringResource(android.R.string.cancel),
            icon = Icons.Rounded.Refresh,
            isDestructive = true,
            onConfirm = {
                showResetDialog = false
                action.submit({ AutoBrightness.resetAll(context) }) {
                    val stock = AutoBrightness.Curve()
                    savedCurve = stock
                    draftCurve = stock
                    savedMemory = AutoBrightness.STOCK_MEMORY_MINUTES
                    draftMemory = savedMemory
                    Toast.makeText(context, R.string.ab_reset_done, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showResetDialog = false },
        )
    }
}

@Composable
private fun AutoBrightnessHeroCard(active: Boolean, autoOn: Boolean, lux: Float) {
    val context = LocalContext.current.applicationContext
    val level = liveSnapshot<Float?>(null, intervalMs = 500, active = active && autoOn) {
        AutoBrightness.currentLevel(context)
    }
    StatusCard(
        title = stringResource(R.string.ab_title),
        value = if (autoOn) {
            stringResource(
                R.string.ab_hero_live,
                if (lux < 0f) "–" else formatLux(lux),
                level?.let { stringResource(R.string.parts_percent, (it * 100f).roundToInt()) }
                    ?: stringResource(R.string.parts_unavailable),
            )
        } else {
            stringResource(R.string.ab_hero_off)
        },
        summary = stringResource(R.string.ab_hero_detail),
        icon = R.drawable.ic_auto_brightness,
        containerColor = if (autoOn) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (autoOn) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        iconContainerColor = if (autoOn) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        iconContentColor = if (autoOn) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LiveCurvePreview(
    lux: Float,
    base: Pair<FloatArray, FloatArray>,
    tuned: Pair<FloatArray, FloatArray>,
) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val grid = MaterialTheme.colorScheme.outlineVariant
    val basePath = remember { Path() }
    val tunedPath = remember { Path() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 10f)) }
    val previewLabel = stringResource(R.string.ab_curve_preview)
    val motion = MaterialTheme.motionScheme

    var fromY by remember(base.second.size) { mutableStateOf(tuned.second.copyOf()) }
    var targetY by remember(base.second.size) { mutableStateOf(tuned.second.copyOf()) }
    val transition = remember(base.second.size) { Animatable(1f) }
    val animatedLux by animateFloatAsState(
        targetValue = lux.coerceAtLeast(0f),
        animationSpec = motion.defaultEffectsSpec(),
        label = "ab_lux_marker",
    )

    LaunchedEffect(tuned) {
        val next = tuned.second
        if (fromY.size == next.size && targetY.size == next.size) {
            val t = transition.value
            fromY = FloatArray(next.size) { i -> fromY[i] + (targetY[i] - fromY[i]) * t }
            targetY = next.copyOf()
            transition.snapTo(0f)
            transition.animateTo(1f, animationSpec = motion.defaultSpatialSpec())
            fromY = next.copyOf()
        } else {
            fromY = next.copyOf()
            targetY = next.copyOf()
            transition.snapTo(1f)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(16.dp),
        ) {
            Canvas(
                Modifier.fillMaxWidth().height(152.dp)
                    .semantics { contentDescription = previewLabel },
            ) {
                val maxLux = base.first.last()
                val logMaxLux = log10(maxLux + 1f)
                val logMaxNits = log10(base.second.last() + 1f)
                fun x(l: Float) = size.width * (log10(l + 1f) / logMaxLux).coerceIn(0f, 1f)
                fun y(n: Float) = size.height * (1f - log10(n + 1f) / logMaxNits)

                var decade = 10f
                while (decade < maxLux) {
                    val px = x(decade)
                    drawLine(grid, Offset(px, 0f), Offset(px, size.height), 1.dp.toPx())
                    decade *= 10f
                }

                val t = transition.value
                val ys = FloatArray(tuned.second.size) { i ->
                    val start = fromY.getOrElse(i) { tuned.second[i] }
                    val end = targetY.getOrElse(i) { tuned.second[i] }
                    start + (end - start) * t
                }

                basePath.reset()
                base.first.forEachIndexed { i, l ->
                    val p = Offset(x(l), y(base.second[i]))
                    if (i == 0) basePath.moveTo(p.x, p.y) else basePath.lineTo(p.x, p.y)
                }

                tunedPath.reset()
                tuned.first.forEachIndexed { i, l ->
                    val p = Offset(x(l), y(ys[i]))
                    if (i == 0) tunedPath.moveTo(p.x, p.y) else tunedPath.lineTo(p.x, p.y)
                }

                drawPath(
                    basePath,
                    outline,
                    style = Stroke(2.dp.toPx(), pathEffect = dashEffect, cap = StrokeCap.Round),
                )
                drawPath(
                    tunedPath,
                    primary,
                    style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                if (lux >= 0f) {
                    val xs = tuned.first
                    val i = xs.indexOfFirst { it >= animatedLux }.let { if (it < 0) xs.lastIndex else it }
                    val end = Offset(x(xs[i]), y(ys[i]))
                    val center = if (i == 0) {
                        end
                    } else {
                        val start = Offset(x(xs[i - 1]), y(ys[i - 1]))
                        val denom = (x(xs[i]) - start.x).takeIf { it > 0.001f } ?: 1f
                        lerp(start, end, ((x(animatedLux) - start.x) / denom).coerceIn(0f, 1f))
                    }
                    drawCircle(primary.copy(alpha = 0.22f), 11.dp.toPx(), center)
                    drawCircle(primary, 5.5.dp.toPx(), center)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.width(14.dp).height(2.dp).background(outline))
                Text(
                    stringResource(R.string.ab_curve_legend_stock),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.width(14.dp).height(3.dp).background(primary))
                Text(
                    stringResource(R.string.ab_curve_legend_tuned),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = primary,
                )
            }
        }
    }
}

@Composable
private fun CurveRangeSliderRow(
    shape: RoundedCornerShape,
    title: String,
    summary: String,
    value: Int,
    enabled: Boolean,
    onDraft: (Int) -> Unit,
    onCommit: () -> Unit,
) {
    val percentText = stringResource(R.string.parts_percent, value)
    PartsSliderRow(
        title = title,
        value = value.toFloat(),
        displayValue = percentText,
        valueRange = AutoBrightness.CURVE_RANGE.first.toFloat()..
            AutoBrightness.CURVE_RANGE.last.toFloat(),
        enabled = enabled,
        summary = summary,
        shape = shape,
        onValueChange = { onDraft(it.roundToInt()) },
        onValueChangeFinished = onCommit,
    )
}

@Composable
private fun rememberAmbientLux(context: Context, active: Boolean): Float {
    var lux by remember { mutableFloatStateOf(-1f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(context, lifecycle, active) {
        if (!active) {
            return@DisposableEffect onDispose {}
        }
        val sm = context.getSystemService(SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
        var registered = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                lux = event.values[0]
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
        }
        fun register() {
            if (!registered && sensor != null) {
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                registered = true
            }
        }
        fun unregister() {
            if (registered) {
                sm?.unregisterListener(listener)
                registered = false
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }
        onDispose {
            lifecycle.removeObserver(observer)
            unregister()
        }
    }
    return lux
}

private fun formatLux(lux: Float): String =
    if (lux < 10f) String.format(Locale.US, "%.1f", lux) else lux.roundToInt().toString()
