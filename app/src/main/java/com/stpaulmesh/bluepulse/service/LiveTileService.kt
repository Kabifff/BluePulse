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

import android.service.quicksettings.TileService
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** A Quick Settings tile that follows [changes] for as long as the panel shows it. */
abstract class LiveTileService : TileService() {
    private val scope = MainScope()
    private var listening: Job? = null

    /** Emits whenever the tile should be redrawn. */
    protected abstract val changes: Flow<*>

    protected abstract fun updateTile()

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
        listening?.cancel()
        listening = scope.launch { changes.collect { updateTile() } }
    }

    override fun onStopListening() {
        listening?.cancel()
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
