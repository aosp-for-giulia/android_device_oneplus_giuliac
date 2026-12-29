// SPDX-License-Identifier: Apache-2.0
package org.lineageos.settings.oneplus

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.io.File
import java.io.IOException

internal object Ltpo {
    private const val OFF = 0
    private const val ADAPTIVE = 1
    private const val ALL_BRIGHTNESS = 2
    private const val KEY = "ltpo_mode"
    private const val INDICATOR = "panel_rate_indicator"
    private val node = File("/sys/kernel/oplus_display/ltpo_mode")

    private fun prefs(context: Context) = context.createDeviceProtectedStorageContext()
        .getSharedPreferences("device_settings", Context.MODE_PRIVATE)

    private fun read(): Int? = try {
        node.bufferedReader().use { it.readLine() }?.trim()?.toIntOrNull()
            ?.takeIf { it in OFF..ALL_BRIGHTNESS }
    } catch (e: IOException) {
        Log.w("OnePlusParts", "Cannot read LTPO mode", e)
        null
    }

    @Synchronized
    private fun apply(context: Context, mode: Int): Boolean {
        if (mode !in OFF..ALL_BRIGHTNESS) return false
        if (read() != mode) {
            try {
                node.writeText(mode.toString())
            } catch (e: IOException) {
                Log.e("OnePlusParts", "Cannot set LTPO mode", e)
                return false
            }
            if (read() != mode) return false
        }
        prefs(context).edit().putInt(KEY, mode).apply()
        return true
    }

    fun indicatorEnabled(context: Context) = prefs(context).getBoolean(INDICATOR, false)

    private fun syncIndicator(context: Context) {
        val intent = Intent(context, PanelRateService::class.java)
        if (indicatorEnabled(context)) context.startService(intent) else context.stopService(intent)
    }

    @JvmStatic
    @Synchronized
    fun restore(context: Context) {
        if (indicatorEnabled(context)) syncIndicator(context)
        if (node.exists()) apply(context, prefs(context).getInt(KEY, OFF))
    }

    @Composable
    fun Controls(active: Boolean, action: HardwareAction) {
        val context = LocalContext.current
        var revision by remember { mutableIntStateOf(0) }
        val mode = liveSnapshot<Int?>(null, intervalMs = null, refreshKey = revision,
            active = active, read = { read() })
        val enabled = mode != null && mode != OFF
        fun select(target: Int) {
            action.submit({ apply(context, target) }, onFailure = { revision++ }) { revision++ }
        }

        var indicator by remember { mutableStateOf(indicatorEnabled(context)) }
        PartsSectionCard(
            title = stringResource(R.string.panel_refresh_title),
            icon = Icons.Rounded.Speed,
        ) {
            PartsSwitchRow(
                title = stringResource(R.string.ltpo_title),
                summary = stringResource(if (mode == null) R.string.ltpo_unavailable else R.string.ltpo_summary),
                checked = enabled,
                enabled = mode != null && !action.busy,
                index = 0, count = 3,
            ) { select(if (it) ADAPTIVE else OFF) }
            PartsSwitchRow(
                title = stringResource(R.string.ltpo_all_brightness_title),
                summary = stringResource(R.string.ltpo_all_brightness_summary),
                checked = mode == ALL_BRIGHTNESS,
                enabled = enabled && !action.busy,
                index = 1, count = 3,
            ) { select(if (it) ALL_BRIGHTNESS else ADAPTIVE) }
            PartsSwitchRow(
                title = stringResource(R.string.panel_rate_title),
                summary = stringResource(R.string.panel_rate_summary),
                checked = indicator,
                enabled = indicator || mode != null,
                index = 2, count = 3,
            ) {
                prefs(context).edit().putBoolean(INDICATOR, it).apply()
                indicator = it
                syncIndicator(context)
            }
        }
    }
}
