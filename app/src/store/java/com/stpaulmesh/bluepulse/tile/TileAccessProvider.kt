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

/** The store build has no internet access, so it can't sign in to Tile: no direct Tile ringing. */
object TileAccessProvider {
    fun create(@Suppress("UNUSED_PARAMETER") context: Context): TileAccess? = null
}
