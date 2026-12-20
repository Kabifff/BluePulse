/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.update

import android.content.Context

/** F-Droid / Google Play build: the store delivers updates, so there is no self-updater. */
object UpdaterProvider {
    fun create(@Suppress("UNUSED_PARAMETER") context: Context): AppUpdater? = null
}
