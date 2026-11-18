/*
 * SPDX-FileCopyrightText: 2026 Lunaris AOSP
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.oneplus

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

abstract class ExtrasTileService : TileService() {
    protected abstract fun enabled(): Boolean?
    protected abstract fun setEnabled(enabled: Boolean): Boolean

    override fun onStartListening() {
        super.onStartListening()
        KernelTuning.WORKER.execute { refreshTile() }
    }

    override fun onClick() {
        super.onClick()
        KernelTuning.WORKER.execute {
            val previous = enabled() ?: return@execute
            if (!setEnabled(!previous)) {
                mainExecutor.execute {
                    Toast.makeText(this, R.string.parts_write_failed, Toast.LENGTH_SHORT).show()
                }
            }
            refreshTile()
        }
    }

    private fun refreshTile() {
        val state = enabled()
        mainExecutor.execute {
            val tile = qsTile ?: return@execute
            tile.state = when (state) {
                true -> Tile.STATE_ACTIVE
                false -> Tile.STATE_INACTIVE
                null -> Tile.STATE_UNAVAILABLE
            }
            tile.updateTile()
        }
    }
}

class ThermalLimiterTileService : ExtrasTileService() {
    override fun enabled(): Boolean? {
        val enabled = DeviceExtras.isSystemUser() &&
            DeviceExtras.prefs(this).getBoolean(DeviceExtras.THERMAL_ENABLED, false)
        return enabled.takeIf { it || DeviceExtras.thermalSupported() }
    }

    override fun setEnabled(enabled: Boolean) =
        DeviceExtras.setEnabled(this, DeviceExtras.THERMAL_ENABLED, enabled)
}

class OtgTileService : ExtrasTileService() {
    override fun enabled() = DeviceExtras.otgEnabled()

    override fun setEnabled(enabled: Boolean) = DeviceExtras.setOtg(this, enabled)
}
