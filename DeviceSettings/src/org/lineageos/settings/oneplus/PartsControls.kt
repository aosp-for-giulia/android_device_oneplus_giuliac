/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package org.lineageos.settings.oneplus

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.State
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val hardwareDispatcher = KernelTuning.WORKER.asCoroutineDispatcher()

private fun isAnimatorMotionEnabled(context: Context): Boolean =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }.getOrDefault(true)

@Composable
internal fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var enabled by remember(context) { mutableStateOf(isAnimatorMotionEnabled(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                enabled = isAnimatorMotionEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return enabled
}

@Composable
internal fun <T> liveSnapshot(
    initial: T,
    intervalMs: Long? = 1000,
    refreshKey: Any? = null,
    active: Boolean = true,
    read: suspend () -> T,
): T {
    val state = remember { mutableStateOf(initial) }
    PollHardware(state, intervalMs, refreshKey, active, read)
    return state.value
}

@Composable
internal fun <T> PollHardware(
    state: MutableState<T>,
    intervalMs: Long?,
    refreshKey: Any?,
    active: Boolean,
    read: suspend () -> T,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestRead by rememberUpdatedState(read)
    LaunchedEffect(state, lifecycle, intervalMs, refreshKey, active) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            do {
                state.value = withContext(Dispatchers.IO) { latestRead() }
                if (intervalMs != null) delay(intervalMs)
            } while (intervalMs != null)
        }
    }
}

@Stable
internal class HardwareAction(private val scope: CoroutineScope, private val onError: () -> Unit) {
    var busy by mutableStateOf(false)
        private set

    fun submit(
        action: () -> Boolean,
        onFailure: () -> Unit = {},
        onSuccess: () -> Unit = {},
    ) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val applied = withContext(hardwareDispatcher + NonCancellable) {
                    try {
                        action()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: RuntimeException) {
                        Log.w("OnePlusParts", "Unable to apply hardware settings", e)
                        false
                    }
                }
                if (applied) {
                    onSuccess()
                } else {
                    onFailure()
                    onError()
                }
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun rememberHardwareAction(): HardwareAction {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return remember(scope, context) {
        HardwareAction(scope) {
            Toast.makeText(context, R.string.parts_write_failed, Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
internal fun Modifier.expressivePress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    scaleDown: Float = 0.96f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed && enabled) scaleDown else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "expressive_press_scale",
    )
    return graphicsLayer {
        val scale = scaleState.value
        scaleX = scale
        scaleY = scale
    }
}

internal fun groupedCardShape(
    first: Boolean,
    last: Boolean,
    outerCorner: Dp = 24.dp,
    innerCorner: Dp = 6.dp,
): RoundedCornerShape = RoundedCornerShape(
    topStart = if (first) outerCorner else innerCorner,
    topEnd = if (first) outerCorner else innerCorner,
    bottomStart = if (last) outerCorner else innerCorner,
    bottomEnd = if (last) outerCorner else innerCorner,
)

@Composable
internal fun segmentedShape(
    index: Int,
    count: Int,
    pressed: Boolean? = null,
): RoundedCornerShape {
    val motion = MaterialTheme.motionScheme
    val outer = 24.dp
    val inner = 6.dp
    val morphed = 14.dp
    val topTarget = if (pressed == true) morphed else if (index == 0) outer else inner
    val bottomTarget = if (pressed == true) morphed else if (index == count - 1) outer else inner
    if (pressed == null) {
        return RoundedCornerShape(
            topStart = topTarget,
            topEnd = topTarget,
            bottomStart = bottomTarget,
            bottomEnd = bottomTarget,
        )
    }
    val top by animateDpAsState(topTarget, motion.fastSpatialSpec(), label = "seg_top")
    val bottom by animateDpAsState(bottomTarget, motion.fastSpatialSpec(), label = "seg_bottom")
    return RoundedCornerShape(
        topStart = top,
        topEnd = top,
        bottomStart = bottom,
        bottomEnd = bottom,
    )
}

@Composable
internal fun PartsPageScaffold(
    title: Int,
    showTitle: Boolean,
    scrolled: Boolean,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            PartsTopAppBar(
                title = stringResource(title),
                showTitle = showTitle,
                scrolled = scrolled,
                actions = actions,
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        content = content,
    )
}

@Composable
internal fun PartsScaffold(
    title: Int,
    onBack: () -> Unit,
    listState: LazyListState? = null,
    forceTitle: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val showTitle by remember(listState, forceTitle) {
        derivedStateOf {
            forceTitle || (listState != null && listState.firstVisibleItemIndex > 0)
        }
    }
    val scrolled by remember(listState, forceTitle) {
        derivedStateOf {
            forceTitle || (
                listState != null &&
                    (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8)
                )
        }
    }
    Scaffold(
        topBar = {
            PartsTopAppBar(
                title = stringResource(title),
                showTitle = showTitle,
                scrolled = scrolled,
                navigationIcon = { PartsBackButton(onBack) },
                actions = actions,
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        content = content,
    )
}

internal fun Modifier.partsContentWidth(): Modifier =
    fillMaxWidth().wrapContentWidth().widthIn(max = 640.dp).fillMaxWidth()

@Composable
internal fun ScrollControls(
    padding: PaddingValues,
    bottomPadding: Dp = 0.dp,
    onScrollChanged: ((Boolean, Boolean) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    if (onScrollChanged != null) {
        val showTitle by remember { derivedStateOf { scrollState.value > 72 } }
        val isScrolled by remember { derivedStateOf { scrollState.value > 8 } }
        LaunchedEffect(showTitle, isScrolled) {
            onScrollChanged(showTitle, isScrolled)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .consumeWindowInsets(padding)
            .verticalScroll(scrollState)
            .partsContentWidth()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp + bottomPadding),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        content = content,
    )
}

@Composable
internal fun PartsList(
    padding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    bottomPadding: Dp = 0.dp,
    useNavigationBarsPadding: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    val baseModifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .consumeWindowInsets(padding)
        .let { if (useNavigationBarsPadding) it.navigationBarsPadding() else it }
        .imePadding()
        .partsContentWidth()

    LazyColumn(
        modifier = baseModifier,
        state = listState,
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 8.dp,
            bottom = 16.dp + bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
internal fun PartsSearchBar(
    query: String,
    onChange: (String) -> Unit,
    placeholderRes: Int,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberPartsHaptics()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextField(
                value = query,
                onValueChange = onChange,
                placeholder = {
                    Text(
                        text = stringResource(placeholderRes),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                modifier = Modifier.weight(1f),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    cursorColor = MaterialTheme.colorScheme.primary,
                ),
                singleLine = true,
            )
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = scaleIn(MaterialTheme.motionScheme.fastSpatialSpec()) +
                    fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = scaleOut(MaterialTheme.motionScheme.fastSpatialSpec()) +
                    fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                IconButton(
                    onClick = {
                        haptics.perform(PartsHaptic.CLICK)
                        onChange("")
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.parts_clear_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun GroupHeading(label: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(label),
        modifier = modifier.padding(start = 6.dp, top = 8.dp, bottom = 6.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmallEmphasized,
    )
}

/** Splits list items into a pinned configured section above the remaining items. */
internal fun <T> LazyListScope.partitionedItems(
    items: List<T>,
    pinnedConfigured: Set<String>,
    key: (T) -> String,
    configuredLabel: Int,
    otherLabel: Int,
    allLabel: Int,
    itemContent: @Composable LazyItemScope.(index: Int, count: Int, item: T) -> Unit,
) {
    val (configured, remaining) = items.partition { key(it) in pinnedConfigured }
    if (configured.isNotEmpty()) {
        item(key = "group_configured") {
            GroupHeading(configuredLabel)
        }
        itemsIndexed(configured, key = { _, item -> key(item) }) { index, item ->
            itemContent(index, configured.size, item)
        }
    }
    if (remaining.isNotEmpty()) {
        item(key = "group_remaining") {
            GroupHeading(if (configured.isNotEmpty()) otherLabel else allLabel)
        }
        itemsIndexed(remaining, key = { _, item -> key(item) }) { index, item ->
            itemContent(index, remaining.size, item)
        }
    }
}

@Composable
internal fun partsFilterChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    labelColor = MaterialTheme.colorScheme.onSurface,
    iconColor = MaterialTheme.colorScheme.onSurface,
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.5f),
    disabledLabelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
    disabledSelectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
)

@Composable
internal fun partsFilterChipBorder(enabled: Boolean, selected: Boolean): BorderStroke =
    FilterChipDefaults.filterChipBorder(
        enabled = enabled,
        selected = selected,
        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
        selectedBorderColor = MaterialTheme.colorScheme.primary,
        disabledBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        borderWidth = 1.dp,
        selectedBorderWidth = 1.dp,
    )

@Composable
internal fun PartsSectionCard(
    title: String,
    icon: ImageVector? = null,
    @DrawableRes iconDrawable: Int? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    expanded: Boolean = true,
    onToggleExpand: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haptics = rememberPartsHaptics()
    val headerBottomPadding by animateDpAsState(
        targetValue = when {
            !expanded -> 0.dp
            subtitle != null -> 14.dp
            else -> 16.dp
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "section_header_padding",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "section_chevron_rotation",
    )
    val disclosureState = if (onToggleExpand != null) {
        stringResource(if (expanded) R.string.parts_expanded else R.string.parts_collapsed)
    } else null

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .let { base ->
                        if (onToggleExpand != null) {
                            base
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    haptics.perform(PartsHaptic.CLICK)
                                    onToggleExpand()
                                }
                                .semantics {
                                    disclosureState?.let { stateDescription = it }
                                }
                        } else {
                            base
                        }
                    }
                    .padding(bottom = headerBottomPadding.coerceAtLeast(0.dp)),
            ) {
                if (icon != null || iconDrawable != null) {
                    Surface(
                        modifier = Modifier.size(42.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (icon != null) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                )
                            } else if (iconDrawable != null) {
                                Icon(
                                    painter = painterResource(iconDrawable),
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (subtitle != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (trailing != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    trailing()
                }
                if (onToggleExpand != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.rotate(chevronRotation),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = content,
            )
        }
    }
}

@Composable
internal fun ControlCard(
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

@Composable
internal fun SegmentedSurface(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val animatedContainer by animateColorAsState(
        targetValue = containerColor,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "seg_container",
    )
    if (onClick != null) {
        val haptics = rememberPartsHaptics()
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        Surface(
            onClick = {
                haptics.perform(PartsHaptic.CLICK)
                onClick()
            },
            enabled = enabled,
            interactionSource = interaction,
            modifier = modifier
                .fillMaxWidth()
                .expressivePress(interaction, enabled = enabled, scaleDown = 0.985f),
            shape = segmentedShape(index, count, pressed && enabled),
            color = animatedContainer,
            contentColor = contentColor,
            content = content,
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = segmentedShape(index, count),
            color = animatedContainer,
            contentColor = contentColor,
            content = content,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PartsNavRow(
    title: String,
    summary: String? = null,
    index: Int = 0,
    count: Int = 1,
    icon: ImageVector? = null,
    @DrawableRes iconDrawable: Int? = null,
    badge: String? = null,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onClick: () -> Unit,
) {
    SegmentedSurface(
        index = index,
        count = count,
        containerColor = if (enabled) containerColor else containerColor.copy(alpha = 0.6f),
        onClick = onClick,
        enabled = enabled,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null || iconDrawable != null) {
                PartsIconBadge(
                    icon = icon,
                    iconDrawable = iconDrawable,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.primary,
                    enabled = enabled,
                )
            }
            val alpha = if (enabled) 1f else 0.48f
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (badge != null) {
                    // Place badge alongside or directly under the title so long pills never crush summary width.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelMediumEmphasized.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                } else {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                    )
                }
                if (!summary.isNullOrEmpty()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PartsSwitchRow(
    title: String,
    summary: String = "",
    checked: Boolean,
    enabled: Boolean = true,
    index: Int = 0,
    count: Int = 1,
    icon: ImageVector? = null,
    @DrawableRes iconDrawable: Int? = null,
    leading: (@Composable () -> Unit)? = null,
    badgeText: String? = null,
    uncheckedContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onChange: (Boolean) -> Unit,
) {
    val haptics = rememberPartsHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled -> uncheckedContainerColor.copy(alpha = 0.6f)
            checked -> MaterialTheme.colorScheme.secondaryContainer
            else -> uncheckedContainerColor
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "switch_row_container",
    )
    val titleColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            checked -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "switch_row_title",
    )
    val subtitleColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            checked -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "switch_row_subtitle",
    )
    val iconContainerColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
            checked -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "switch_icon_bg",
    )
    val iconTintColor by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            checked -> MaterialTheme.colorScheme.onPrimary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "switch_icon_tint",
    )
    val iconScaleState = animateFloatAsState(
        targetValue = if (checked && enabled) 1.04f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "switch_icon_scale",
    )
    val shape = segmentedShape(index = index, count = count, pressed = pressed && enabled)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePress(interactionSource = interactionSource, enabled = enabled, scaleDown = 0.985f)
            .clip(shape),
        shape = shape,
        color = containerColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Switch,
                    onValueChange = {
                        haptics.toggle(it)
                        onChange(it)
                    },
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) {
                    Box(modifier = Modifier.graphicsLayer {
                        val scale = iconScaleState.value
                        scaleX = scale
                        scaleY = scale
                    }) {
                        leading()
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                } else if (icon != null || iconDrawable != null) {
                    Surface(
                        modifier = Modifier
                            .size(40.dp)
                            .graphicsLayer {
                                val scale = iconScaleState.value
                                scaleX = scale
                                scaleY = scale
                            },
                        shape = RoundedCornerShape(13.dp),
                        color = iconContainerColor,
                        contentColor = iconTintColor,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (icon != null) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else if (iconDrawable != null) {
                                Icon(
                                    painter = painterResource(iconDrawable),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = titleColor,
                        )
                        if (badgeText != null && checked) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                contentColor = MaterialTheme.colorScheme.primary,
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmallEmphasized.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (summary.isNotEmpty()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = subtitleColor,
                        )
                    }
                }
            }

            ExpressiveSwitchThumb(checked = checked, enabled = enabled)
        }
    }
}

@Composable
internal fun ExpressiveSwitchThumb(
    checked: Boolean,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        enabled = enabled,
        onCheckedChange = null,
        thumbContent = {
            val motion = MaterialTheme.motionScheme
            AnimatedContent(
                targetState = checked,
                transitionSpec = {
                    (scaleIn(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()))
                        .togetherWith(scaleOut(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()))
                },
                label = "switch_thumb_icon",
            ) { isChecked ->
                Icon(
                    imageVector = if (isChecked) Icons.Rounded.Check else Icons.Rounded.Close,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                )
            }
        },
    )
}

@Composable
internal fun MasterSwitchCard(
    title: String,
    summary: String,
    @DrawableRes icon: Int,
    checked: Boolean,
    enabled: Boolean,
    vectorIcon: ImageVector? = null,
    onChange: (Boolean) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    val haptics = rememberPartsHaptics()
    val container by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "master_container",
    )
    val contentColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "master_content",
    )
    val iconBg by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "master_icon_bg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = motion.defaultEffectsSpec(),
        label = "master_icon_tint",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (checked) 1.05f else 1f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "master_icon_scale",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed && enabled) 18.dp else 28.dp,
        animationSpec = motion.fastSpatialSpec(),
        label = "master_corner",
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePress(interactionSource = interaction, enabled = enabled, scaleDown = 0.98f)
            .clip(RoundedCornerShape(corner))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = LocalIndication.current,
                onValueChange = {
                    haptics.toggle(it)
                    onChange(it)
                },
            ),
        shape = RoundedCornerShape(corner),
        color = container,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier
                    .size(46.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    },
                shape = RoundedCornerShape(15.dp),
                color = iconBg,
                contentColor = iconTint,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (vectorIcon != null) {
                        Icon(vectorIcon, contentDescription = null, modifier = Modifier.size(24.dp))
                    } else {
                        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp))
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = if (enabled) 0.85f else 0.50f),
                )
            }
            ExpressiveSwitchThumb(checked = checked, enabled = enabled)
        }
    }
}

@Composable
internal fun PartsIconBadge(
    icon: ImageVector? = null,
    @DrawableRes iconDrawable: Int? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    size: Dp = 40.dp,
    shape: Shape = RoundedCornerShape(13.dp),
    enabled: Boolean = true,
) {
    val alpha = if (enabled) 1f else 0.45f
    Surface(
        modifier = Modifier.size(size),
        shape = shape,
        color = containerColor.copy(alpha = containerColor.alpha * alpha),
        contentColor = contentColor.copy(alpha = contentColor.alpha * alpha),
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                icon != null -> Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                iconDrawable != null -> Icon(
                    painterResource(iconDrawable),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
internal fun PartsIcon(
    @DrawableRes icon: Int,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    size: Dp = 42.dp,
    shape: Shape = RoundedCornerShape(14.dp),
) {
    PartsIconBadge(
        iconDrawable = icon,
        containerColor = containerColor,
        contentColor = contentColor,
        size = size,
        shape = shape,
    )
}

@Composable
internal fun CardHeading(title: String, summary: String? = null) {
    Column(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        if (summary != null) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun SliderHeading(
    title: String,
    value: String,
    summary: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    text = value,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelLargeEmphasized.copy(
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
        if (summary != null) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun PartsSliderRow(
    title: String,
    value: Float,
    displayValue: String,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    enabled: Boolean = true,
    summary: String? = null,
    shape: Shape = RoundedCornerShape(18.dp),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
) {
    val haptics = rememberPartsHaptics()
    var lastHapticStep by remember { mutableIntStateOf(value.roundToInt()) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = containerColor,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            SliderHeading(title = title, value = displayValue, summary = summary)
            Spacer(modifier = Modifier.height(6.dp))
            val showTicks = steps in 1..20
            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = { newValue ->
                    val intVal = newValue.roundToInt()
                    if (intVal != lastHapticStep) {
                        haptics.perform(PartsHaptic.TEXTURE_TICK)
                        lastHapticStep = intVal
                    }
                    onValueChange(newValue)
                },
                onValueChangeFinished = onValueChangeFinished,
                valueRange = valueRange,
                steps = steps,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        stateDescription = displayValue
                    },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    activeTickColor = if (showTicks) {
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                    } else {
                        Color.Transparent
                    },
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    inactiveTickColor = if (showTicks) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    } else {
                        Color.Transparent
                    },
                ),
            )
        }
    }
}

@Composable
internal fun StatusCard(
    value: String,
    @DrawableRes icon: Int,
    title: String? = null,
    summary: String? = null,
    badge: String? = null,
    vectorIcon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    iconContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    val motion = MaterialTheme.motionScheme
    val animatedBg by animateColorAsState(containerColor, motion.defaultEffectsSpec(), label = "status_bg")
    val animatedFg by animateColorAsState(contentColor, motion.defaultEffectsSpec(), label = "status_fg")
    val animatedIconBg by animateColorAsState(iconContainerColor, motion.defaultEffectsSpec(), label = "status_ibg")
    val animatedIconFg by animateColorAsState(iconContentColor, motion.defaultEffectsSpec(), label = "status_ifg")
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = animatedBg,
        contentColor = animatedFg,
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PartsIconBadge(
                icon = vectorIcon,
                iconDrawable = icon,
                containerColor = animatedIconBg,
                contentColor = animatedIconFg,
                size = 48.dp,
                shape = MaterialShapes.Cookie9Sided.toShape(),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = animatedFg.copy(alpha = 0.86f),
                    )
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmallEmphasized.copy(
                        fontFeatureSettings = "tnum",
                    ),
                )
                if (summary != null) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = animatedFg.copy(alpha = 0.85f),
                    )
                }
            }
            if (badge != null) {
                Surface(
                    shape = CircleShape,
                    color = animatedFg.copy(alpha = 0.12f),
                    contentColor = animatedFg,
                ) {
                    Text(
                        text = badge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelMediumEmphasized.copy(
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ControlRow(
    title: String,
    summary: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val haptics = rememberPartsHaptics()
    val interaction = remember { MutableInteractionSource() }
    val clickModifier = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .expressivePress(interaction, enabled = enabled, scaleDown = 0.985f)
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = {
                    haptics.perform(PartsHaptic.CLICK)
                    onClick()
                },
            )
    }
    val alpha = if (enabled) 1f else 0.48f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .then(clickModifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            )
            if (summary != null) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun <T> PartsInlineSelector(
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    val haptics = rememberPartsHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { index, (value, label) ->
            val isSelected = value == selected
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val corner by animateDpAsState(
                targetValue = when {
                    pressed && enabled -> 10.dp
                    isSelected -> 22.dp
                    else -> 8.dp
                },
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "inline_selector_corner",
            )
            val startCorner = if (index == 0) 22.dp else corner
            val endCorner = if (index == options.lastIndex) 22.dp else corner
            val itemBg by animateColorAsState(
                targetValue = when {
                    !enabled && isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    isSelected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                },
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "inline_selector_bg",
            )
            val itemFg by animateColorAsState(
                targetValue = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    isSelected -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "inline_selector_fg",
            )

            Surface(
                selected = isSelected,
                enabled = enabled,
                onClick = {
                    if (!isSelected) {
                        haptics.perform(PartsHaptic.CLICK)
                        onSelect(value)
                    }
                },
                interactionSource = interactionSource,
                modifier = Modifier
                    .weight(1f)
                    .expressivePress(interactionSource = interactionSource, enabled = enabled, scaleDown = 0.95f)
                    .semantics { role = Role.RadioButton },
                shape = RoundedCornerShape(
                    topStart = startCorner,
                    bottomStart = startCorner,
                    topEnd = endCorner,
                    bottomEnd = endCorner,
                ),
                color = itemBg,
                contentColor = itemFg,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = label,
                        style = if (isSelected) {
                            MaterialTheme.typography.labelLargeEmphasized
                        } else {
                            MaterialTheme.typography.labelLarge
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PartsReveal(visible: Boolean, content: @Composable () -> Unit) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
    ) { content() }
}

@Composable
internal fun OptionRow(
    title: String,
    summary: String,
    options: List<Pair<String, String>>,
    value: String,
    enabled: Boolean,
    leading: (@Composable () -> Unit)? = null,
    sheetGesturesEnabled: Boolean = true,
    select: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val available = enabled && options.isNotEmpty()
    val haptics = rememberPartsHaptics()
    val pillInteraction = remember { MutableInteractionSource() }
    val pillPressed by pillInteraction.collectIsPressedAsState()
    val pillCorner by animateDpAsState(
        targetValue = when {
            pillPressed && available -> 10.dp
            open -> 12.dp
            else -> 18.dp
        },
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "option_pill_corner",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = available, role = Role.Button) {
                haptics.perform(PartsHaptic.TICK)
                open = true
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (available) 1f else 0.50f),
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (available) 1f else 0.50f),
            )
        }
        Surface(
            shape = RoundedCornerShape(pillCorner),
            color = if (available) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            contentColor = if (available) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.50f)
            },
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowDropDown,
                contentDescription = null,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp).size(20.dp),
            )
        }
    }

    if (open) {
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = (options.indexOfFirst { it.first == value } - 2).coerceAtLeast(0),
        )
        PartsSheet(title, onDismiss = { open = false }, sheetGesturesEnabled = sheetGesturesEnabled) { close ->
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f, fill = false).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                itemsIndexed(options, key = { _, item -> item.first }) { index, (key, label) ->
                    val selected = key == value
                    val bg by animateColorAsState(
                        if (selected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "sheet_option_bg",
                    )
                    Surface(
                        shape = if (selected) RoundedCornerShape(20.dp) else segmentedShape(index, options.size),
                        color = bg,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .selectable(selected, enabled = available, role = Role.RadioButton) {
                                    haptics.perform(PartsHaptic.CLICK)
                                    close { select(key) }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null, enabled = available)
                            Text(
                                text = label,
                                style = if (selected) {
                                    MaterialTheme.typography.bodyLargeEmphasized
                                } else {
                                    MaterialTheme.typography.bodyLarge
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PartsConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = stringResource(android.R.string.ok),
    dismissLabel: String = stringResource(android.R.string.cancel),
    icon: ImageVector = Icons.Rounded.Info,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberPartsHaptics()
    val iconContainer = if (isDestructive) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val iconTint = if (isDestructive) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    val confirmBg = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val confirmFg = if (isDestructive) {
        MaterialTheme.colorScheme.onError
    } else {
        MaterialTheme.colorScheme.onPrimary
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Surface(
                modifier = Modifier.size(60.dp),
                shape = if (isDestructive) {
                    MaterialShapes.SoftBurst.toShape()
                } else {
                    MaterialShapes.Cookie9Sided.toShape()
                },
                color = iconContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = iconTint,
                    )
                }
            }
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    haptics.perform(PartsHaptic.CONFIRM)
                    onConfirm()
                },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = confirmBg,
                    contentColor = confirmFg,
                ),
            ) {
                Text(
                    text = confirmLabel,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Text(
                    text = dismissLabel,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        iconContentColor = iconTint,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.extraLarge,
    )
}

@Composable
internal fun ResetSheet(enabled: Boolean, onDismiss: () -> Unit, onReset: () -> Unit) {
    PartsConfirmDialog(
        title = stringResource(R.string.parts_reset),
        message = stringResource(R.string.parts_reset_summary),
        confirmLabel = stringResource(R.string.parts_reset_button),
        dismissLabel = stringResource(android.R.string.cancel),
        icon = Icons.Rounded.Refresh,
        isDestructive = true,
        onConfirm = {
            if (enabled) onReset()
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun PartsLoadingState(
    message: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        ContainedLoadingIndicator(
            modifier = Modifier.size(64.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            indicatorColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun PartsErrorState(
    message: String,
    actionLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Surface(
            modifier = Modifier.size(68.dp),
            shape = MaterialShapes.SoftBurst.toShape(),
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        if (onRetry != null && actionLabel != null) {
            Button(
                onClick = onRetry,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(actionLabel, style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }
    }
}

@Composable
internal fun PartsEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Surface(
            modifier = Modifier.size(72.dp),
            shape = MaterialShapes.Clover4Leaf.toShape(),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun PartsInfoBanner(
    text: String,
    icon: ImageVector = Icons.Rounded.Info,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Animated 8-core bar visualizer modeled after LunarisDolby's waveform banner. */
@Composable
internal fun AnimatedCoreVisualizer(
    coreLevels: List<Float>,
    modifier: Modifier = Modifier,
    barColor: Color = MaterialTheme.colorScheme.primary,
    accentColor: Color = MaterialTheme.colorScheme.tertiary,
) {
    val motionEnabled = rememberMotionEnabled()
    val hasActive = coreLevels.any { it > 0.05f }
    val shouldAnimate = motionEnabled && hasActive
    val animatedLevels = List(8) { index ->
        val target = coreLevels.getOrElse(index) { 0.4f }
        animateFloatAsState(
            targetValue = target,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "core_bar_$index",
        )
    }

    val phaseState: State<Float>?
    val swellState: State<Float>?
    if (shouldAnimate) {
        val infiniteTransition = rememberInfiniteTransition(label = "core_visualizer")
        phaseState = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "core_phase",
        )
        swellState = infiniteTransition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1750, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "core_swell_val",
        )
    } else {
        phaseState = null
        swellState = null
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val count = animatedLevels.size
        val slotWidth = w / count
        val barWidth = (slotWidth * 0.48f).coerceAtLeast(3.dp.toPx())
        val radius = barWidth / 2f
        val centerY = h / 2f
        val maxHalfHeight = centerY * 0.88f
        val phase = phaseState?.value ?: 0f
        val swell = swellState?.value ?: 0.94f

        for (index in 0 until count) {
            val baseLevel = animatedLevels[index].value.coerceIn(0f, 1f)
            val position = (index + 0.5f) / count
            val centerX = position * w
            val ripple = if (shouldAnimate && baseLevel > 0.05f) {
                0.82f + 0.18f * sin(phase + index * 0.85f)
            } else {
                1f
            }
            val level = (baseLevel * ripple * swell).coerceIn(0f, 1f)
            val halfHeight = maxHalfHeight * level
            val color = if (baseLevel > 0.6f) {
                lerpColor(barColor, accentColor, (baseLevel - 0.6f) / 0.4f)
            } else {
                barColor
            }
            val alpha = if (baseLevel <= 0.05f) 0.35f else (0.45f + baseLevel * 0.55f).coerceIn(0f, 1f)

            if (halfHeight <= radius * 1.1f) {
                drawCircle(
                    color = color.copy(alpha = alpha),
                    radius = radius * 0.85f,
                    center = Offset(centerX, centerY),
                )
            } else {
                drawRoundRect(
                    color = color.copy(alpha = alpha),
                    topLeft = Offset(centerX - radius, centerY - halfHeight),
                    size = Size(barWidth, halfHeight * 2f),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
        }
    }
}

private fun lerpColor(from: Color, to: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = from.red + (to.red - from.red) * t,
        green = from.green + (to.green - from.green) * t,
        blue = from.blue + (to.blue - from.blue) * t,
        alpha = from.alpha + (to.alpha - from.alpha) * t,
    )
}

internal fun thermalStatusLabelRes(status: Int, fallback: Int = R.string.parts_unavailable): Int =
    when (status) {
        android.os.PowerManager.THERMAL_STATUS_NONE -> R.string.thermal_none
        android.os.PowerManager.THERMAL_STATUS_LIGHT -> R.string.thermal_light
        android.os.PowerManager.THERMAL_STATUS_MODERATE -> R.string.thermal_moderate
        android.os.PowerManager.THERMAL_STATUS_SEVERE -> R.string.thermal_severe
        android.os.PowerManager.THERMAL_STATUS_CRITICAL -> R.string.thermal_critical
        android.os.PowerManager.THERMAL_STATUS_EMERGENCY -> R.string.thermal_emergency
        android.os.PowerManager.THERMAL_STATUS_SHUTDOWN -> R.string.thermal_shutdown
        else -> fallback
    }

internal fun requestAddQuickSettingsTile(
    context: Context,
    serviceClass: Class<out TileService>,
    @StringRes labelRes: Int,
    @DrawableRes iconRes: Int,
) {
    context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
        ComponentName(context, serviceClass),
        context.getText(labelRes),
        Icon.createWithResource(context, iconRes),
        context.mainExecutor,
    ) { result ->
        if (result >= StatusBarManager.TILE_ADD_REQUEST_ERROR_MISMATCHED_PACKAGE) {
            Toast.makeText(
                context,
                R.string.parts_write_failed,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}

@Composable
private fun PartsSheet(
    title: String,
    onDismiss: () -> Unit,
    sheetGesturesEnabled: Boolean = true,
    content: @Composable ColumnScope.(close: (() -> Unit) -> Unit) -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptics = rememberPartsHaptics()
    var closing by remember { mutableStateOf(false) }
    val close: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch {
                sheet.hide()
                if (!sheet.isVisible) onDismiss()
            }
            action()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        sheetGesturesEnabled = sheetGesturesEnabled,
        dragHandle = if (sheetGesturesEnabled) { { BottomSheetDefaults.DragHandle() } } else null,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
                IconButton(
                    onClick = {
                        haptics.perform(PartsHaptic.CLICK)
                        close {}
                    },
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(android.R.string.cancel))
                }
            }
            content(close)
        }
    }
}
