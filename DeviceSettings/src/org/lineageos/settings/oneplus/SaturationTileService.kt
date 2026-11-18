/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class SaturationTileService : TileService() {
    override fun onStartListening() {
        val level = Saturation.getSaved(this)
        qsTile?.apply {
            if (!DeviceExtras.isSystemUser()) {
                subtitle = getString(R.string.parts_unavailable)
                state = Tile.STATE_UNAVAILABLE
                updateTile()
                return
            }
            subtitle = getString(R.string.parts_percent, level)
            state = if (level == Saturation.DEFAULT) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        if (!DeviceExtras.isSystemUser()) return
        val intent = Intent(this, DeviceSettingsActivity::class.java)
            .putExtra(EXTRA_OPEN_DISPLAY, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivityAndCollapse(
            PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE),
        )
    }

    companion object {
        internal const val EXTRA_OPEN_DISPLAY = "open_display"
    }
}
