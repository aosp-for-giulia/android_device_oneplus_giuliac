/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus

import android.app.GameManager
import android.app.GameModeConfiguration
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private data class Game(
    val packageName: String,
    val name: String,
    val mode: Int,
    val modes: List<Int>,
    val custom: GameModeConfiguration?,
)

private suspend fun readGames(context: Context, manager: GameManager): List<Game> {
    val packageManager = context.packageManager
    val gameSpace = GameModePresets.gameSpaceEntries(context).associateBy { it.substringBefore('=') }
    val launchers = packageManager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
        PackageManager.ResolveInfoFlags.of(0),
    ).map { it.activityInfo }
        .distinctBy { it.packageName }
        .filter { it.applicationInfo.category == ApplicationInfo.CATEGORY_GAME || it.packageName in gameSpace }

    val pending = launchers.mapNotNull { launcher ->
        val app = launcher.applicationInfo
        try {
            val available = manager.getAvailableGameModes(app.packageName)
            val presets = GameModePresets.prepare(context, app, available)
            if (presets.isEmpty()) null else app.packageName to presets
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (e: RuntimeException) {
            Log.w("OnePlusParts", "Cannot prepare game presets for ${app.packageName}", e)
            null
        }
    }.toMutableList()
    // GameManager refreshes its mode cache after the DeviceConfig write returns.
    withTimeoutOrNull(2_000) {
        while (pending.isNotEmpty()) {
            pending.removeAll { (packageName, presets) ->
                val available = manager.getAvailableGameModes(packageName)
                presets.all { it in available }
            }
            if (pending.isNotEmpty()) delay(100)
        }
    }
    if (pending.isNotEmpty()) {
        Log.w("OnePlusParts", "Game presets did not load for ${pending.map { it.first }}")
    }
    return launchers.mapNotNull { launcher ->
        val packageName = launcher.packageName
        val info = manager.getGameModeInfo(packageName) ?: return@mapNotNull null
        val modes = info.availableGameModes.filter(::knownGameMode)
        val preferred = gameSpace[packageName]?.substringAfter('=', "")?.toIntOrNull()
        val mode = preferred?.takeIf { it in modes } ?: info.activeGameMode
        Game(
            packageName = packageName,
            name = launcher.loadLabel(packageManager).toString(),
            mode = mode,
            modes = modes,
            custom = info.getGameModeConfiguration(GameManager.GAME_MODE_CUSTOM),
        )
    }.sortedBy { it.name.lowercase() }
}

private fun knownGameMode(mode: Int) = mode in GameManager.GAME_MODE_STANDARD..GameManager.GAME_MODE_CUSTOM

private fun setCustomMode(manager: GameManager, game: Game, fps: Int, scale: Float): Boolean {
    val config = GameModeConfiguration.Builder()
        .setFpsOverride(fps)
        .setScalingFactor(scale)
        .build()
    manager.updateCustomGameModeConfiguration(game.packageName, config)
    val applied = manager.getGameModeInfo(game.packageName)
        ?.getGameModeConfiguration(GameManager.GAME_MODE_CUSTOM) ?: return false
    return applied.fpsOverride == fps && applied.scalingFactor == scale
}

private fun setGameMode(context: Context, manager: GameManager, game: Game, mode: Int): Boolean =
    try {
        if (mode !in manager.getAvailableGameModes(game.packageName)) {
            false
        } else {
            val previous = manager.getGameMode(game.packageName)
            manager.setGameMode(game.packageName, mode)
            if (manager.getGameMode(game.packageName) != mode) {
                false
            } else {
                // GameSpace reads this game preference every time it starts a game session.
                val entries = GameModePresets.gameSpaceEntries(context).filterNot {
                    it.substringBefore('=') == game.packageName
                } + "${game.packageName}=$mode"
                if (Settings.System.putString(
                        context.contentResolver, GameModePresets.GAMESPACE_GAMES,
                        entries.joinToString(";"),
                    )
                ) {
                    true
                } else {
                    manager.setGameMode(game.packageName, previous)
                    false
                }
            }
        }
    } catch (e: RuntimeException) {
        Log.w("OnePlusParts", "Cannot change Android game mode", e)
        false
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GameModeScreen(active: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val manager = remember(context) { context.getSystemService(GameManager::class.java) }
    var query by rememberSaveable { mutableStateOf("") }
    var revision by rememberSaveable { mutableIntStateOf(0) }
    val result = liveSnapshot<Result<List<Game>>?>(null, intervalMs = null, refreshKey = revision, active = active) {
        try {
            Result.success(manager?.let { readGames(context, it) }.orEmpty())
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            Log.w("OnePlusParts", "Cannot load Android game modes", e)
            Result.failure(e)
        }
    }
    val games = result?.getOrNull()
    val pinnedConfigured = remember(games != null) {
        games?.filter { knownGameMode(it.mode) && it.mode != GameManager.GAME_MODE_STANDARD }
            ?.mapTo(mutableSetOf()) { it.packageName }
    }
    val matching = remember(games, query) {
        val list = games.orEmpty()
        if (query.isBlank()) list
        else list.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }
    val action = rememberHardwareAction()
    val listState = rememberLazyListState()

    PartsScaffold(
        title = R.string.game_mode_title,
        onBack = onBack,
        listState = listState,
        forceTitle = (result == null && manager != null) || result?.isFailure == true,
    ) { padding ->
        PartsList(padding, listState) {
            item(key = "heading") {
                Column(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    PartsPageHeading(
                        title = stringResource(R.string.game_mode_title),
                        subtitle = stringResource(R.string.parts_game_mode_subtitle),
                        badgeIcon = Icons.Rounded.SportsEsports,
                    )
                    LiveThermalBanner(active)
                    GameModeDescriptions()
                    if (!games.isNullOrEmpty()) {
                        PartsSearchBar(query, { query = it }, R.string.game_search)
                    }
                }
            }
            if (result == null && manager != null) {
                item(key = "loading") {
                    PartsLoadingState(stringResource(R.string.games_loading))
                }
            } else if (result?.isFailure == true) {
                item(key = "error") {
                    PartsErrorState(
                        message = stringResource(R.string.games_load_failed),
                        actionLabel = stringResource(R.string.games_retry),
                        onRetry = { revision++ },
                    )
                }
            } else if (matching.isEmpty()) {
                item(key = "empty") {
                    PartsEmptyState(
                        icon = if (games.isNullOrEmpty()) Icons.Rounded.SportsEsports else Icons.Rounded.SearchOff,
                        title = stringResource(
                            when {
                                manager == null -> R.string.parts_unavailable
                                games.isNullOrEmpty() -> R.string.no_games
                                else -> R.string.no_game_matches
                            },
                        ),
                    )
                }
            } else {
                partitionedItems(
                    items = matching,
                    pinnedConfigured = pinnedConfigured.orEmpty(),
                    key = { it.packageName },
                    configuredLabel = R.string.parts_group_configured,
                    otherLabel = R.string.game_other_games,
                    allLabel = R.string.game_all_games,
                ) { index, count, game ->
                    val isConfigured = knownGameMode(game.mode) && game.mode != GameManager.GAME_MODE_STANDARD
                    val rowBg by animateColorAsState(
                        targetValue = if (isConfigured) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                        label = "game_row_bg",
                    )
                    SegmentedSurface(
                        index = index,
                        count = count,
                        modifier = Modifier.animateItem(),
                        containerColor = rowBg,
                    ) {
                        Column {
                            OptionRow(
                                title = game.name,
                                summary = modeLabel(game.mode),
                                options = game.modes.map { it.toString() to modeLabel(it) },
                                value = game.mode.toString(),
                                enabled = !action.busy && game.modes.size > 1,
                                leading = { AppLauncherIcon(game.packageName) },
                            ) { value ->
                                if (manager != null) {
                                    action.submit({
                                        setGameMode(context, manager, game, value.toInt())
                                    }) { revision++ }
                                }
                            }
                            if (manager != null) {
                                PartsReveal(game.mode == GameManager.GAME_MODE_CUSTOM) {
                                    CustomModeControls(game, manager, action) { revision++ }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveThermalBanner(active: Boolean) {
    val context = LocalContext.current.applicationContext
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val thermal = liveSnapshot(-1, active = active) { power?.currentThermalStatus ?: -1 }
    val (container, content, iconBg, iconFg) = when {
        thermal <= PowerManager.THERMAL_STATUS_NONE -> listOf(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
        )
        thermal <= PowerManager.THERMAL_STATUS_MODERATE -> listOf(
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
        title = stringResource(R.string.thermal_status),
        value = thermalLabel(thermal),
        icon = R.drawable.ic_thermal_settings,
        containerColor = container,
        contentColor = content,
        iconContainerColor = iconBg,
        iconContentColor = iconFg,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GameModeDescriptions() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "game_mode_disclosure",
    )
    val disclosureState = stringResource(if (expanded) R.string.parts_expanded else R.string.parts_collapsed)
    ControlCard {
        ControlRow(
            title = stringResource(R.string.game_modes_heading),
            onClick = { expanded = !expanded },
            modifier = Modifier.semantics { stateDescription = disclosureState },
        ) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.rotate(rotation))
        }
        PartsReveal(expanded) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ModeDescription(R.string.game_mode_performance, R.string.game_mode_performance_summary)
                ModeDescription(R.string.game_mode_battery, R.string.game_mode_battery_summary)
                ModeDescription(R.string.game_mode_custom, R.string.game_mode_custom_summary)
                Text(
                    stringResource(R.string.game_mode_preset_info),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModeDescription(title: Int, summary: Int) {
    Column {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmallEmphasized)
        Text(
            stringResource(summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CustomModeControls(
    game: Game,
    manager: GameManager,
    action: HardwareAction,
    onChanged: () -> Unit,
) {
    val fps = game.custom?.fpsOverride ?: GameModeConfiguration.FPS_OVERRIDE_NONE
    val scale = game.custom?.scalingFactor ?: 1f
    val percent = (scale * 100).roundToInt()
    val fpsChoices = remember { listOf(GameModeConfiguration.FPS_OVERRIDE_NONE, 30, 40, 60, 90, 120) }
    val scaleChoices = remember { listOf(70, 80, 90, 100) }
    val haptics = rememberPartsHaptics()

    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.game_fps_limit), style = MaterialTheme.typography.labelLargeEmphasized)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            fpsChoices.forEach { option ->
                val selected = fps == option
                val corner by animateDpAsState(
                    targetValue = if (selected) 20.dp else 10.dp,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "fps_chip_corner",
                )
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (!selected) {
                            haptics.perform(PartsHaptic.TICK)
                            action.submit({ setCustomMode(manager, game, option, scale) }, onSuccess = onChanged)
                        }
                    },
                    enabled = !action.busy,
                    shape = RoundedCornerShape(corner),
                    colors = partsFilterChipColors(),
                    border = partsFilterChipBorder(enabled = !action.busy, selected = selected),
                    label = { Text(fpsLabel(option)) },
                )
            }
        }
        Text(stringResource(R.string.game_render_scale), style = MaterialTheme.typography.labelLargeEmphasized)
        PartsInlineSelector(
            options = scaleChoices.map { it to stringResource(R.string.parts_percent, it) },
            selected = percent,
            enabled = !action.busy,
        ) { value ->
            if (percent != value) {
                action.submit({ setCustomMode(manager, game, fps, value / 100f) }, onSuccess = onChanged)
            }
        }
    }
}

@Composable
private fun fpsLabel(fps: Int) = if (fps == GameModeConfiguration.FPS_OVERRIDE_NONE) {
    stringResource(R.string.game_fps_default)
} else {
    stringResource(R.string.game_fps_value, fps)
}

@Composable
private fun modeLabel(mode: Int) = stringResource(
    when (mode) {
        GameManager.GAME_MODE_STANDARD -> R.string.game_mode_standard
        GameManager.GAME_MODE_PERFORMANCE -> R.string.game_mode_performance
        GameManager.GAME_MODE_BATTERY -> R.string.game_mode_battery
        GameManager.GAME_MODE_CUSTOM -> R.string.game_mode_custom
        else -> R.string.parts_unavailable
    },
)

@Composable
private fun thermalLabel(status: Int): String =
    stringResource(thermalStatusLabelRes(status))
