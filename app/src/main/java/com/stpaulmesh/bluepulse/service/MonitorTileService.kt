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

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import androidx.core.content.ContextCompat
import com.stpaulmesh.bluepulse.MainActivity
import com.stpaulmesh.bluepulse.data.ScanManager
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Quick Settings tile: start or stop background Bluetooth monitoring without opening the app. */
class MonitorTileService : LiveTileService() {

    override val changes = ScanManager.state.map { it.isScanning }.distinctUntilChanged()

    override fun onClick() {
        super.onClick()
        if (ScanManager.state.value.isScanning) {
            BleBackgroundService.stop(this)
        } else {
            val scanPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_SCAN
            else Manifest.permission.ACCESS_FINE_LOCATION
            val ready = ContextCompat.checkSelfPermission(this, scanPermission) == PackageManager.PERMISSION_GRANTED &&
                ScanManager.bluetoothAdapter?.isEnabled == true
            val started = ready && runCatching { BleBackgroundService.start(this) }.isSuccess
            if (!started) openAppAndScan()
        }
        updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openAppAndScan() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_START_SCAN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 7, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun updateTile() {
        val tile = qsTile ?: return
        val scanning = ScanManager.state.value.isScanning
        tile.state = if (scanning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (scanning) "Monitoring" else "Off"
        }
        tile.updateTile()
    }
}
