// SPDX-FileCopyrightText: 2026 The LineageOS Project
// SPDX-License-Identifier: Apache-2.0

package org.lineageos.settings.oneplus

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.concurrent.Executors

class EarbudTileService : TileService() {
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshTile()
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        if (!receiverRegistered) {
            registerReceiver(receiver, melodyBluetoothIntentFilter(), Context.RECEIVER_EXPORTED)
            receiverRegistered = true
        }
        refreshTile()
    }

    override fun onStopListening() {
        unregisterReceiverIfNeeded()
        super.onStopListening()
    }

    override fun onDestroy() {
        unregisterReceiverIfNeeded()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (!DeviceExtras.isSystemUser()) return
        val snapshot = queryMelodySnapshot(this)
        if (!snapshot.melodyAvailable || !snapshot.bluetoothEnabled || snapshot.earbuds.isEmpty()) {
            updateTile(snapshot)
            return
        }
        val connected = snapshot.earbuds.filter { it.connected }
        val target = when {
            connected.size == 1 -> connected[0]
            connected.isEmpty() && snapshot.earbuds.size == 1 -> snapshot.earbuds[0]
            else -> null
        }
        val (requestCode, launchIntent) = if (target != null) {
            val intent = Intent(target.intent)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            (target.device.address.hashCode() and 0x7fffffff).coerceAtLeast(1) to intent
        } else {
            0 to Intent(this, EarbudPickerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivityAndCollapse(
            PendingIntent.getActivity(
                this,
                requestCode,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    }

    private fun unregisterReceiverIfNeeded() {
        if (!receiverRegistered) return
        unregisterReceiver(receiver)
        receiverRegistered = false
    }

    private fun refreshTile() {
        WORKER.execute {
            val snapshot = queryMelodySnapshot(this)
            mainExecutor.execute { updateTile(snapshot) }
        }
    }

    private fun updateTile(snapshot: MelodySnapshot) {
        val tile = qsTile ?: return
        val connected = snapshot.earbuds.filter { it.connected }
        if (!DeviceExtras.isSystemUser() || !snapshot.melodyAvailable) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.subtitle = getString(R.string.parts_unavailable)
        } else if (!snapshot.bluetoothEnabled) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.subtitle = getString(R.string.earbud_tile_bluetooth_off)
        } else if (snapshot.earbuds.isEmpty()) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.subtitle = getString(R.string.earbud_tile_no_paired)
        } else if (connected.isNotEmpty()) {
            tile.state = Tile.STATE_ACTIVE
            tile.subtitle = if (connected.size == 1) {
                connected[0].label
            } else {
                resources.getQuantityString(
                    R.plurals.earbud_tile_connected_count,
                    connected.size,
                    connected.size,
                )
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = getString(R.string.earbud_tile_disconnected)
        }
        tile.updateTile()
    }

    companion object {
        private val WORKER = Executors.newSingleThreadExecutor()
    }
}
