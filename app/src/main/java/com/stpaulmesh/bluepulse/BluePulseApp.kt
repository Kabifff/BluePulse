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
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import com.stpaulmesh.bluepulse.data.AutoConnector
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import com.stpaulmesh.bluepulse.data.BatteryHistoryStore
import com.stpaulmesh.bluepulse.data.ConnectionHistoryStore
import com.stpaulmesh.bluepulse.data.ScanLog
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
    lateinit var batteryHistory: BatteryHistoryStore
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
        ScanLog.init(this, settings)
        batteryHistory = BatteryHistoryStore(this, settings)
        EarbudsMonitor.onReading = batteryHistory::recordEarbuds
        listenForBatteryReports()
        listenForBluetoothOn()
    }

    /**
     * Android announces a headset's new battery level with a broadcast apps can only hear while
     * running, so this catches the readings that come in while Blue Pulse is alive. Connects are
     * also read by [com.stpaulmesh.bluepulse.service.BluetoothEventReceiver], app closed or not.
     */
    @SuppressLint("MissingPermission")
    private fun listenForBatteryReports() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1).takeIf { it in 0..100 } ?: return
                val device: BluetoothDevice = (if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }) ?: return
                batteryHistory.recordDevice(device.address, runCatching { device.name }.getOrNull(), level)
            }
        }
        // A protected system broadcast: only Android can send it.
        runCatching {
            ContextCompat.registerReceiver(this, receiver, IntentFilter(ACTION_BATTERY_LEVEL_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        }
    }

    /** Connect the preferred audio device when Bluetooth comes on (only heard while Blue Pulse runs). */
    private fun listenForBluetoothOn() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) != BluetoothAdapter.STATE_ON) return
                if (!settings.autoConnectOnBluetoothOn.value || settings.autoConnectOrder.value.isEmpty()) return
                // Give Android a moment: it reconnects the last device by itself first.
                android.os.Handler(mainLooper).postDelayed({ AutoConnector.run(this@BluePulseApp, settings) }, 4_000)
            }
        }
        runCatching {
            ContextCompat.registerReceiver(this, receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        }
    }

    private companion object {
        const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
    }
}
