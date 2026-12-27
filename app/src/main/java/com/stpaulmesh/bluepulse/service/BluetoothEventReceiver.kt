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
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import com.stpaulmesh.bluepulse.BluePulseApp
import com.stpaulmesh.bluepulse.data.AudioRule
import com.stpaulmesh.bluepulse.data.ConnectionEvent
import com.stpaulmesh.bluepulse.data.EarbudsMonitor
import com.stpaulmesh.bluepulse.data.LocationHelper
import com.stpaulmesh.bluepulse.data.batteryPercent
import com.stpaulmesh.bluepulse.data.bluetoothDevice
import com.stpaulmesh.bluepulse.data.pressMediaKey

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
        val device = intent.bluetoothDevice() ?: return
        val app = context.applicationContext as? BluePulseApp ?: return
        val address = device.address ?: return
        val name = runCatching { device.name }.getOrNull()
        val where = LocationHelper.lastKnown(context)
        app.connectionHistory.record(
            ConnectionEvent(address, name, connected, System.currentTimeMillis(), where?.lat, where?.lon)
        )

        // AirPods / Beats: battery popup and ear detection run while they're connected.
        if (!connected) {
            EarbudsMonitor.onAudioDeviceDisconnected(address)
            return
        }
        EarbudsMonitor.onAudioDeviceConnected(address, name)

        // The rest happens a few seconds from now. Android may end the app's process as soon as a
        // receiver is done, so it's only told so after the last step.
        val pending = goAsync()
        val handler = Handler(Looper.getMainLooper())
        // Android restores its own remembered volume a moment after the audio profile connects,
        // so wait a little before applying ours.
        app.settings.audioRule(address)?.let { rule -> handler.postDelayed({ applyRule(rule, context) }, APPLY_DELAY_MS) }
        // Headsets report their battery level a few seconds after connecting.
        handler.postDelayed({
            try {
                app.batteryHistory.recordDevice(address, name, device.batteryPercent())
            } finally {
                pending.finish()
            }
        }, BATTERY_READ_DELAY_MS)
    }

    private fun applyRule(rule: AudioRule, context: Context) {
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java) ?: return
            rule.volumePercent?.let { pct ->
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (max * pct.coerceIn(0, 100) + 50) / 100, 0)
            }
            if (rule.resumePlayback) audio.pressMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
        }.onFailure { Log.w("BluetoothEventReceiver", "Couldn't apply the audio rule", it) }
    }

    private companion object {
        const val APPLY_DELAY_MS = 3_000L
        const val BATTERY_READ_DELAY_MS = 6_000L
    }
}
