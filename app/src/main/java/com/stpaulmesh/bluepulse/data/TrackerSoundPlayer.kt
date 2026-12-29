/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import com.stpaulmesh.bluepulse.domain.TrackerType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Asks an item tracker to beep so it can be found. Uses the non-owner "play sound" command
 * from the cross-industry unwanted-tracker specification (DULT), and falls back to the
 * AirTag sound characteristic. Trackers usually only accept this while away from their owner,
 * so failure doesn't mean the tracker isn't there.
 */
class TrackerSoundPlayer(private val context: Context) {

    private class Target(val service: UUID, val characteristic: UUID, val command: ByteArray)

    private val targets = listOf(
        Target(
            UUID.fromString("15190001-12F4-C226-88ED-2AC5579F2A85"),
            UUID.fromString("8E0C0001-1D68-FB92-BF61-48377421680E"),
            byteArrayOf(0x00, 0x03) // Sound_Start opcode 0x0300, little-endian
        ),
        Target(
            UUID.fromString("7DFC9000-7D1C-4951-86AA-8D9728F8D66C"),
            UUID.fromString("7DFC9001-7D1C-4951-86AA-8D9728F8D66C"),
            byteArrayOf(0xAF.toByte())
        )
    )

    /** Returns a short message for the user describing what happened. */
    @SuppressLint("MissingPermission")
    suspend fun playSound(address: String, type: TrackerType = TrackerType.UNKNOWN_TRACKER): String {
        val device = runCatching { ScanManager.bluetoothAdapter?.getRemoteDevice(address) }.getOrNull()
            ?: return "Device not available."
        val connected = CompletableDeferred<Boolean>()
        val discovered = CompletableDeferred<Boolean>()
        var written = CompletableDeferred<Boolean>()
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) connected.complete(true)
                else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    connected.complete(false); discovered.complete(false); written.complete(false)
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                discovered.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                written.complete(status == BluetoothGatt.GATT_SUCCESS)
            }
        }
        val gatt = runCatching { device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) }.getOrNull()
            ?: return "Couldn't connect."
        try {
            if (withTimeoutOrNull(10_000) { connected.await() } != true) {
                return if (type == TrackerType.TILE) "The Tile didn't accept a connection (it may be connected to its owner's phone). Use the arrow to find it."
                else "The tracker didn't accept a connection."
            }
            gatt.discoverServices()
            if (withTimeoutOrNull(10_000) { discovered.await() } != true) return "Couldn't read the tracker's services."
            for (t in targets) {
                val c = gatt.getService(t.service)?.getCharacteristic(t.characteristic) ?: continue
                written = CompletableDeferred()
                val started = if (Build.VERSION.SDK_INT >= 33) {
                    gatt.writeCharacteristic(c, t.command, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == android.bluetooth.BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    c.value = t.command
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(c)
                }
                if (started && withTimeoutOrNull(5_000) { written.await() } == true) {
                    return "Sound requested. Listen for the tracker."
                }
            }
            return if (type == TrackerType.TILE) {
                "This Tile didn't accept the sound command. Tiles only ring for their owner's account — use the arrow and the beeps in Find to walk to it."
            } else {
                "This tracker doesn't offer a sound command right now (most only beep when away from their owner)."
            }
        } finally {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }
}
