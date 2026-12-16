// SPDX-FileCopyrightText: 2026 The LineageOS Project
// SPDX-License-Identifier: Apache-2.0

package org.lineageos.settings.oneplus

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

private const val MELODY_PACKAGE = "com.oplus.melody"
private const val MELODY_ACTION = "oplus.intent.action.MELODY_DISPLAY_EARPHONE"
private val supportedName = Regex(
    """^(OnePlus (Nord )?Buds|OnePlus Bullets Wireless|OPPO Enco)\b""",
    RegexOption.IGNORE_CASE,
)

internal data class MelodyEarbud(
    val device: BluetoothDevice,
    val label: String,
    val intent: Intent,
    val connected: Boolean = false,
)

internal data class MelodySnapshot(
    val bluetoothEnabled: Boolean,
    val melodyAvailable: Boolean,
    val earbuds: List<MelodyEarbud>,
)

internal fun resolveMelodyActivity(context: Context): ComponentName? {
    val action = Intent(MELODY_ACTION).setPackage(MELODY_PACKAGE)
    val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
    val activity = context.packageManager.resolveActivity(action, flags)?.activityInfo
        ?: return null
    if (!activity.exported || activity.packageName != MELODY_PACKAGE) return null
    return ComponentName(MELODY_PACKAGE, activity.name)
}

internal fun queryMelodySnapshot(context: Context): MelodySnapshot {
    val component = resolveMelodyActivity(context)
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    val bluetoothEnabled = adapter?.isEnabled == true
    if (component == null || adapter == null || !bluetoothEnabled) {
        return MelodySnapshot(
            bluetoothEnabled = bluetoothEnabled,
            melodyAvailable = component != null,
            earbuds = emptyList(),
        )
    }

    val earbuds = try {
        val raw = adapter.bondedDevices.mapNotNull { device ->
            // A local rename should affect the label, not Melody's model lookup.
            val name = device.name ?: return@mapNotNull null
            if (!supportedName.containsMatchIn(name)) return@mapNotNull null
            val intent = Intent(MELODY_ACTION)
                .setComponent(component)
                .putExtra("device_mac_info", device.address)
                .putExtra("device_name", name)
            val connected = try {
                device.isConnected
            } catch (_: SecurityException) {
                false
            }
            MelodyEarbud(device, device.alias ?: name, intent, connected)
        }
        // Distinguish two pairs of the same model without showing full addresses.
        val counts = raw.groupingBy { it.label }.eachCount()
        raw.map {
            if (counts[it.label] == 1) it else it.copy(label = "${it.label} · ${it.device.address.takeLast(5)}")
        }.sortedWith(compareByDescending<MelodyEarbud> { it.connected }.thenBy { it.label })
    } catch (_: SecurityException) {
        emptyList()
    }
    return MelodySnapshot(
        bluetoothEnabled = true,
        melodyAvailable = true,
        earbuds = earbuds,
    )
}

internal fun melodyBluetoothIntentFilter(): IntentFilter = IntentFilter().apply {
    addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
    addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
    addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
    addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
    addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
    addAction(BluetoothDevice.ACTION_NAME_CHANGED)
    addAction(BluetoothDevice.ACTION_ALIAS_CHANGED)
}

internal fun launchMelodyEarbud(context: Context, earbud: MelodyEarbud): Boolean {
    try {
        if (earbud.device.bondState == BluetoothDevice.BOND_BONDED) {
            context.startActivity(earbud.intent)
            return true
        }
    } catch (_: ActivityNotFoundException) {
        // Melody may have been disabled since the list was loaded.
    } catch (_: SecurityException) {
        // Bluetooth access may have been revoked.
    }
    Toast.makeText(context, R.string.parts_earbud_unavailable, Toast.LENGTH_SHORT).show()
    return false
}

@Composable
internal fun rememberMelodySnapshot(active: Boolean): MelodySnapshot? {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState<MelodySnapshot?>(null, active, lifecycle) {
        if (!active) return@produceState
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val changes = Channel<Unit>(Channel.CONFLATED)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    changes.trySend(Unit)
                }
            }
            context.registerReceiver(receiver, melodyBluetoothIntentFilter(), Context.RECEIVER_EXPORTED)
            try {
                changes.trySend(Unit)
                for (change in changes) {
                    value = withContext(Dispatchers.IO) { queryMelodySnapshot(context) }
                }
            } finally {
                context.unregisterReceiver(receiver)
            }
        }
    }.value
}

@Composable
internal fun EarbudSettingsRow(earbud: MelodyEarbud, index: Int, count: Int) {
    val context = LocalContext.current
    PartsNavRow(
        title = stringResource(R.string.parts_earbud_settings),
        summary = earbud.label,
        index = index,
        count = count,
        icon = Icons.Rounded.Headphones,
        badge = if (earbud.connected) stringResource(R.string.earbud_connected_badge) else null,
        onClick = { launchMelodyEarbud(context, earbud) },
    )
}
