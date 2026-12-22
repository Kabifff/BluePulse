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

import kotlinx.coroutines.flow.StateFlow

/** How long a Tile rings when Blue Pulse rings it (if the Tile lets the app choose). */
const val TILE_RING_SECONDS = 20

/** A Tile from the user's Tile account whose key Blue Pulse has saved. */
data class SavedTile(val id: String, val name: String)

data class TileAccountState(
    val tiles: List<SavedTile> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null
) {
    val signedIn: Boolean get() = tiles.isNotEmpty()
}

/**
 * Optional, GitHub build only: ring your own Tiles straight from Blue Pulse. Signing in once to
 * the Tile account fetches each Tile's key; the password is sent to Tile and not kept. The store
 * build (F-Droid, Google Play) has no internet access and gets null from [TileAccessProvider].
 */
interface TileAccess {
    val state: StateFlow<TileAccountState>

    /** Signs in, saves the Tiles' keys and forgets the password. Returns true on success. */
    suspend fun signIn(email: String, password: String): Boolean

    /** Deletes every saved key. */
    fun signOut()

    /**
     * Rings the Tile at [address] with its saved key and returns a message for the user, or null
     * when no keys are saved (so the caller can try the standard "play sound" command instead).
     */
    suspend fun ring(address: String): String?
}
