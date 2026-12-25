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

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import com.stpaulmesh.bluepulse.BluePulseApp
import com.stpaulmesh.bluepulse.data.ConnectionEvent
import com.stpaulmesh.bluepulse.data.EarbudsMonitor
import com.stpaulmesh.bluepulse.data.LocationHelper

/**
 * Hears every Bluetooth link going up or down, even when Blue Pulse isn't open. It logs the
 * event (with the phone's last known location) and applies the device's audio rule: a saved
 * media volume and, optionally, "press play".
 */
class BluetoothEventReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
            else -> return
        }
        val device: BluetoothDevice = (if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }) ?: return
        val app = context.applicationContext as? BluePulseApp ?: return
        val address = device.address ?: return
        val name = runCatching { device.name }.getOrNull()
        val where = LocationHelper.lastKnown(context)
        app.connectionHistory.record(
            ConnectionEvent(address, name, connected, System.currentTimeMillis(), where?.lat, where?.lon)
        )

        // AirPods / Beats: battery popup and ear detection run while they're connected.
        if (connected) EarbudsMonitor.onAudioDeviceConnected(name) else EarbudsMonitor.onAudioDeviceDisconnected(name)
        // Battery: headsets report their level a few seconds after connecting.
        if (connected) {
            Handler(Looper.getMainLooper()).postDelayed({
                val level = runCatching { device.javaClass.getMethod("getBatteryLevel").invoke(device) as? Int }.getOrNull()
                app.batteryHistory.recordDevice(address, name, level?.takeIf { it in 0..100 })
            }, BATTERY_READ_DELAY_MS)
        }

        val rule = app.settings.audioRule(address) ?: return
        if (!connected) return
        // Android restores its own remembered volume a moment after the audio profile connects,
        // so wait a little before applying ours.
        val pending = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
                val audio = context.getSystemService(AudioManager::class.java)
                if (audio != null) {
                    rule.volumePercent?.let { pct ->
                        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (max * pct.coerceIn(0, 100) + 50) / 100, 0)
                    }
                    if (rule.resumePlayback) {
                        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
                        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
                    }
                }
            }
            pending.finish()
        }, APPLY_DELAY_MS)
    }

    private companion object {
        const val APPLY_DELAY_MS = 3_000L
        const val BATTERY_READ_DELAY_MS = 6_000L
    }
}
