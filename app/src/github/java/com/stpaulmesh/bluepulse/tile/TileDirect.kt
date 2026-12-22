/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.tile

import android.content.Context
import com.stpaulmesh.bluepulse.data.ScanManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** [TileAccess] for the GitHub build: Tile account sign-in plus ringing over Bluetooth. */
internal class TileDirect(private val context: Context) : TileAccess {
    private val store = TileKeyStore(context)
    private val _state = MutableStateFlow(TileAccountState(tiles = runCatching { store.list() }.getOrDefault(emptyList())))
    override val state: StateFlow<TileAccountState> = _state
    private val ringLock = Mutex()

    override suspend fun signIn(email: String, password: String): Boolean {
        if (email.isBlank() || password.isEmpty()) {
            _state.update { it.copy(error = "Enter your Tile email and password.") }
            return false
        }
        _state.update { it.copy(busy = true, error = null) }
        val result = withContext(Dispatchers.IO) { runCatching { TileApi.fetchTiles(email, password) } }
        val tiles = result.getOrNull()
        if (tiles == null) {
            val e = result.exceptionOrNull()
            _state.update {
                it.copy(
                    busy = false,
                    error = (e as? TileApiException)?.message ?: "Couldn't reach Tile. Check the internet connection and try again."
                )
            }
            return false
        }
        if (tiles.isEmpty()) {
            _state.update { it.copy(busy = false, error = "Signed in, but this Tile account has no Tiles.") }
            return false
        }
        val saved = withContext(Dispatchers.IO) { runCatching { store.save(tiles) }.isSuccess }
        if (!saved) {
            _state.update { it.copy(busy = false, error = "Couldn't save the keys safely on this phone.") }
            return false
        }
        _state.value = TileAccountState(tiles = store.list())
        return true
    }

    override fun signOut() {
        store.clear()
        _state.value = TileAccountState()
    }

    override suspend fun ring(address: String): String? {
        if (!_state.value.signedIn) return null
        val adapter = ScanManager.bluetoothAdapter ?: return "Bluetooth isn't available."
        if (!ringLock.tryLock()) return "Already talking to a Tile. Wait a moment."
        return try {
            val session = TileRingSession(context, adapter, address) { tileId -> store.keyFor(tileId) }
            when (val r = withContext(Dispatchers.Default) { session.ring() }) {
                is TileRingSession.Result.Ringing -> "Ringing ${r.tileName} for ${TileRingSession.RING_SECONDS} seconds."
                is TileRingSession.Result.Failed -> r.message
            }
        } finally {
            ringLock.unlock()
        }
    }
}
