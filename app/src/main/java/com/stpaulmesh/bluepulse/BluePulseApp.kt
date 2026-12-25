/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse

import android.app.Application
import com.stpaulmesh.bluepulse.data.ConnectionHistoryStore
import com.stpaulmesh.bluepulse.data.EarbudsMonitor
import com.stpaulmesh.bluepulse.data.FoundTagStore
import com.stpaulmesh.bluepulse.data.KeyFinders
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.data.SettingsStore
import com.stpaulmesh.bluepulse.data.WifiScanner

class BluePulseApp : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var connectionHistory: ConnectionHistoryStore
        private set
    lateinit var foundTags: FoundTagStore
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        connectionHistory = ConnectionHistoryStore(this)
        foundTags = FoundTagStore(this)
        ScanManager.init(this, settings)
        KeyFinders.init(this, settings)
        WifiScanner.init(this)
        EarbudsMonitor.init(this, settings)
    }
}
