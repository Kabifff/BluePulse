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

/** GitHub build: one app-wide updater, so the install-result receiver can report back to it. */
object UpdaterProvider {
    @Volatile private var instance: GithubAppUpdater? = null

    fun create(context: Context): AppUpdater = github(context)

    internal fun github(context: Context): GithubAppUpdater =
        instance ?: synchronized(this) {
            instance ?: GithubAppUpdater(context).also { instance = it }
        }
}
