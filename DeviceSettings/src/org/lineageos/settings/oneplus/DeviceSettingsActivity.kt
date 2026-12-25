/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.lineageos.settings.oneplus.ui.theme.ExpressiveTheme

internal enum class PartsPage(val depth: Int = 1) {
    MAIN_PAGER(0),
    GAME(1),
    THERMAL_APPS(1),
    CORE_APPS(1),
    AUTO_BRIGHTNESS(1);

    val parent: PartsPage?
        get() = if (this == MAIN_PAGER) null else MAIN_PAGER
}

class DeviceSettingsActivity : ComponentActivity() {
    private var sectionRequest by mutableStateOf<Pair<Int, PartsSection>?>(null)
    private var requestId = 0

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!DeviceExtras.isSystemUser()) {
            finish()
            return
        }
        enableEdgeToEdge()
        val initialSection = sectionForIntent(intent) ?: PartsSection.HOME
        setContent {
            ExpressiveTheme {
                var page by rememberSaveable { mutableStateOf(PartsPage.MAIN_PAGER) }
                var backProgress by remember { mutableFloatStateOf(0f) }
                var backEdge by remember { mutableFloatStateOf(1f) }
                val stateHolder = rememberSaveableStateHolder()
                val focusManager = LocalFocusManager.current
                val motion = MaterialTheme.motionScheme
                val layoutDirection = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
                val navigate: (PartsPage) -> Unit = {
                    focusManager.clearFocus(force = true)
                    backProgress = 0f
                    page = it
                }
                val back: () -> Unit = {
                    page.parent?.let(navigate) ?: finish()
                }
                LaunchedEffect(sectionRequest?.first) {
                    if (sectionRequest != null && page != PartsPage.MAIN_PAGER) {
                        focusManager.clearFocus(force = true)
                        backProgress = 0f
                        page = PartsPage.MAIN_PAGER
                    }
                }
                PredictiveBackHandler(enabled = page.parent != null) { progress: Flow<BackEventCompat> ->
                    try {
                        progress.collect { event ->
                            backProgress = event.progress
                            backEdge = if (event.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                        }
                        back()
                    } catch (e: CancellationException) {
                        backProgress = 0f
                        throw e
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    AnimatedContent(
                        targetState = page,
                        modifier = Modifier.fillMaxSize().clipToBounds(),
                        transitionSpec = {
                            val forward = targetState.depth > initialState.depth
                            val direction = if (forward) layoutDirection else -layoutDirection
                            if (forward) {
                                (
                                    slideInHorizontally(motion.defaultSpatialSpec()) { direction * it / 5 } +
                                        fadeIn(motion.defaultEffectsSpec())
                                    ) togetherWith (
                                    slideOutHorizontally(motion.fastSpatialSpec()) { -direction * it / 10 } +
                                        scaleOut(motion.fastSpatialSpec(), targetScale = 0.96f) +
                                        fadeOut(motion.fastEffectsSpec())
                                    )
                            } else {
                                (
                                    slideInHorizontally(motion.defaultSpatialSpec()) { direction * it / 10 } +
                                        scaleIn(motion.defaultSpatialSpec(), initialScale = 0.96f) +
                                        fadeIn(motion.defaultEffectsSpec())
                                    ) togetherWith (
                                    slideOutHorizontally(motion.fastSpatialSpec()) { -direction * it / 5 } +
                                        fadeOut(motion.fastEffectsSpec())
                                    )
                            }
                        },
                        label = "parts_page",
                    ) { destination ->
                        val active = destination == page
                        val gestureModifier = if (active && backProgress > 0f) {
                            Modifier.fillMaxSize()
                                .graphicsLayer {
                                    val scale = 1f - backProgress * 0.06f
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = backEdge * backProgress * 28.dp.toPx()
                                }
                                .clip(RoundedCornerShape((backProgress * 28f).dp))
                        } else if (active) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier.outgoingPage()
                        }
                        Box(gestureModifier) {
                            stateHolder.SaveableStateProvider(destination.name) {
                                when (destination) {
                                    PartsPage.MAIN_PAGER -> MainPagerScreen(
                                        active = active,
                                        initialSection = initialSection,
                                        sectionRequest = sectionRequest,
                                        onNavigatePage = navigate,
                                    )
                                    PartsPage.GAME -> GameModeScreen(active, back)
                                    PartsPage.THERMAL_APPS -> ThermalAppsScreen(active, back)
                                    PartsPage.CORE_APPS -> CoreProfilesScreen(active, back)
                                    PartsPage.AUTO_BRIGHTNESS -> AutoBrightnessScreen(active, back)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sectionForIntent(intent)?.let { section ->
            requestId++
            sectionRequest = requestId to section
        }
    }

    private fun sectionForIntent(intent: Intent?): PartsSection? {
        if (intent == null) return null
        if (intent.getBooleanExtra(SaturationTileService.EXTRA_OPEN_DISPLAY, false)) {
            return PartsSection.DISPLAY
        }
        if (intent.action != TileService.ACTION_QS_TILE_PREFERENCES) return null
        val component = intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName::class.java)
        return when (component?.className) {
            SaturationTileService::class.java.name -> PartsSection.DISPLAY
            ThermalLimiterTileService::class.java.name -> PartsSection.PERFORMANCE
            OtgTileService::class.java.name, EarbudTileService::class.java.name -> PartsSection.UTILITIES
            OnePlusPartsTileService::class.java.name -> PartsSection.HOME
            else -> null
        }
    }
}

@Composable
private fun MainPagerScreen(
    active: Boolean,
    initialSection: PartsSection,
    sectionRequest: Pair<Int, PartsSection>?,
    onNavigatePage: (PartsPage) -> Unit,
) {
    val sections = PartsSection.entries
    val pagerState = rememberPagerState(
        initialPage = initialSection.ordinal,
        pageCount = { sections.size },
    )
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    var toolbarHeightPx by remember { mutableIntStateOf(0) }
    val navBottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val toolbarBottomPadding = navBottomInset + with(density) { toolbarHeightPx.toDp() } + 36.dp
    val currentSection = sections.getOrElse(pagerState.targetPage) { PartsSection.HOME }

    LaunchedEffect(sectionRequest?.first) {
        sectionRequest?.let { (_, section) ->
            pagerState.animateScrollToPage(section.ordinal)
        }
    }

    Surface(color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val pageActive = active && pagerState.currentPage == page
                when (sections[page]) {
                    PartsSection.HOME -> PartsHomeScreen(
                        active = pageActive,
                        bottomPadding = toolbarBottomPadding,
                        onNavigatePage = onNavigatePage,
                        onNavigateSection = { section ->
                            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                pagerState.animateScrollToPage(section.ordinal)
                            }
                        },
                    )
                    PartsSection.PERFORMANCE -> PartsPerformanceScreen(
                        active = pageActive,
                        bottomPadding = toolbarBottomPadding,
                        onNavigatePage = onNavigatePage,
                    )
                    PartsSection.DISPLAY -> DisplayScreen(
                        active = pageActive,
                        bottomPadding = toolbarBottomPadding,
                        onOpenAutoBrightness = { onNavigatePage(PartsPage.AUTO_BRIGHTNESS) },
                    )
                    PartsSection.UTILITIES -> PartsUtilitiesScreen(
                        active = pageActive,
                        bottomPadding = toolbarBottomPadding,
                    )
                }
            }
            FloatingNavToolbar(
                currentSection = currentSection,
                onNavigate = { section ->
                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        pagerState.animateScrollToPage(section.ordinal)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    )
                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                    .onSizeChanged { toolbarHeightPx = it.height },
            )
        }
    }
}

private fun Modifier.outgoingPage(): Modifier = fillMaxSize()
    .clearAndSetSemantics { hideFromAccessibility() }
    .pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        }
    }
