/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class OnePlusPartsTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = if (DeviceExtras.isSystemUser()) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
            updateTile()
        }
    }

    override fun onClick() {
        if (!DeviceExtras.isSystemUser()) return
        val intent = Intent(this, DeviceSettingsActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivityAndCollapse(
            PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE),
        )
    }
}
