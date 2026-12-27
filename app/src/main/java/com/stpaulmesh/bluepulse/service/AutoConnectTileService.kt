/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.service

import android.os.Build
import android.service.quicksettings.Tile
import com.stpaulmesh.bluepulse.BluePulseApp
import com.stpaulmesh.bluepulse.data.AutoConnector
import kotlinx.coroutines.flow.combine

/** Quick Settings tile: connect your preferred headphones or speaker in one tap. */
class AutoConnectTileService : LiveTileService() {
    override val changes = combine(AutoConnector.running, AutoConnector.status) { _, _ -> }

    override fun onClick() {
        super.onClick()
        val app = application as? BluePulseApp ?: return
        if (AutoConnector.running.value) AutoConnector.cancel() else AutoConnector.run(this, app.settings)
        updateTile()
    }

    override fun updateTile() {
        val tile = qsTile ?: return
        tile.state = if (AutoConnector.running.value) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = AutoConnector.status.value?.take(30) ?: "Tap to connect"
        }
        tile.updateTile()
    }
}
