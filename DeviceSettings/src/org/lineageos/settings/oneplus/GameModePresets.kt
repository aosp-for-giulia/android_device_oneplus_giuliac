/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus

import android.app.GameManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DeviceConfig
import android.provider.Settings
import android.util.KeyValueListParser
import android.util.Log
import android.util.Xml
import com.android.internal.R.styleable
import java.io.IOException
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

internal object GameModePresets {
    private const val TAG = "OnePlusParts"
    private const val NAMESPACE = DeviceConfig.NAMESPACE_GAME_OVERLAY
    internal const val GAMESPACE_GAMES = "gamespace_game_list"
    private const val GAME_MODE_CONFIG = "android.game_mode_config"
    private const val ALLOW_DOWNSCALE = "com.android.graphics.intervention.wm.allowDownscale"
    private const val PERFORMANCE_OPT_IN = "com.android.app.gamemode.performance.enabled"
    private const val BATTERY_OPT_IN = "com.android.app.gamemode.battery.enabled"

    private data class Support(
        val allowDownscale: Boolean = true,
        val allowFpsOverride: Boolean = true,
        val nativePerformance: Boolean = false,
        val nativeBattery: Boolean = false,
    )

    fun gameSpaceEntries(context: Context): List<String> =
        Settings.System.getString(context.contentResolver, GAMESPACE_GAMES)
            .orEmpty().split(';').filter(String::isNotEmpty)

    fun prepare(
        context: Context,
        app: ApplicationInfo,
        available: IntArray,
        atBoot: Boolean = false,
    ): Set<Int> {
        val performance = GameManager.GAME_MODE_PERFORMANCE
        val battery = GameManager.GAME_MODE_BATTERY
        if (available.isEmpty() || (performance in available && battery in available)) {
            return emptySet()
        }

        val support = readSupport(context.packageManager, app.packageName)
        val current = DeviceConfig.getProperty(NAMESPACE, app.packageName).orEmpty()
        val configured = configuredModes(current)
        val presets = mutableListOf<String>()
        if (performance !in available && performance !in configured && support.allowDownscale
                && !support.nativePerformance) {
            presets += "mode=$performance,downscaleFactor=0.9"
        }
        if (battery !in available && battery !in configured && support.allowFpsOverride
                && !support.nativeBattery) {
            presets += "mode=$battery,fps=60"
        }
        if (current.isBlank() && presets.isEmpty() && performance !in available
                && battery !in available) {
            // Keep a base config so Android retains a selected Custom mode across reboots.
            presets += "mode=${GameManager.GAME_MODE_STANDARD}"
        }

        val pending = buildSet {
            if (performance !in available && (support.nativePerformance || support.allowDownscale)) {
                add(performance)
            }
            if (battery !in available && (support.nativeBattery || support.allowFpsOverride)) {
                add(battery)
            }
        }
        if (presets.isNotEmpty()) {
            val value = (listOf(current).filter(String::isNotBlank) + presets).joinToString(":")
            if (!DeviceConfig.setProperty(NAMESPACE, app.packageName, value, false)) {
                Log.w(TAG, "Cannot register game presets for ${app.packageName}")
                return emptySet()
            }
        } else if (app.category != ApplicationInfo.CATEGORY_GAME && current.isNotBlank()
                && (atBoot || pending.isNotEmpty())) {
            reload(context, app.packageName)
        }
        return pending
    }

    private fun configuredModes(config: String): Set<Int> = buildSet {
        val parser = KeyValueListParser(',')
        for (entry in config.split(':').filter(String::isNotBlank)) {
            try {
                parser.setString(entry)
                add(parser.getInt("mode", GameManager.GAME_MODE_UNSUPPORTED))
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Ignoring malformed game mode entry", e)
            }
        }
    }

    private fun readSupport(packageManager: PackageManager, packageName: String): Support {
        val app = packageManager.getApplicationInfo(packageName,
            PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
        try {
            app.loadXmlMetaData(packageManager, GAME_MODE_CONFIG)?.use { parser ->
                var event = parser.eventType
                while (event != XmlPullParser.START_TAG && event != XmlPullParser.END_DOCUMENT) {
                    event = parser.next()
                }
                if (parser.name != "game-mode-config") return Support()
                val attributes = packageManager.getResourcesForApplication(app)
                    .obtainAttributes(Xml.asAttributeSet(parser), styleable.GameModeConfig)
                try {
                    return Support(
                        attributes.getBoolean(styleable.GameModeConfig_allowGameDownscaling, true),
                        attributes.getBoolean(styleable.GameModeConfig_allowGameFpsOverride, true),
                        attributes.getBoolean(styleable.GameModeConfig_supportsPerformanceGameMode, false),
                        attributes.getBoolean(styleable.GameModeConfig_supportsBatteryGameMode, false),
                    )
                } finally {
                    attributes.recycle()
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Cannot read game mode metadata for $packageName", e)
            return Support()
        } catch (e: XmlPullParserException) {
            Log.w(TAG, "Cannot parse game mode metadata for $packageName", e)
            return Support()
        }
        return Support(
            allowDownscale = app.metaData?.getBoolean(ALLOW_DOWNSCALE, true) ?: true,
            nativePerformance = app.metaData?.getBoolean(PERFORMANCE_OPT_IN) == true,
            nativeBattery = app.metaData?.getBoolean(BATTERY_OPT_IN) == true,
        )
    }

    @JvmStatic
    fun restoreGameSpacePresets(context: Context) {
        val manager = context.getSystemService(GameManager::class.java) ?: return
        for (entry in gameSpaceEntries(context)) {
            val packageName = entry.substringBefore('=')
            try {
                val app = context.packageManager.getApplicationInfo(packageName,
                    PackageManager.ApplicationInfoFlags.of(0))
                prepare(context, app, manager.getAvailableGameModes(packageName), atBoot = true)
            } catch (_: PackageManager.NameNotFoundException) {
                // GameSpace can retain entries for uninstalled packages.
            } catch (e: RuntimeException) {
                Log.w(TAG, "Cannot reload game presets for $packageName", e)
            }
        }
    }

    private fun reload(context: Context, packageName: String) {
        // GameManager only scans manifest games on boot. Refresh its DeviceConfig observer
        // for manually added games without rewriting the saved property.
        val uri = Uri.withAppendedPath(Settings.Config.CONTENT_URI, "$NAMESPACE/$packageName")
        context.contentResolver.notifyChange(uri, null, 0)
    }
}
