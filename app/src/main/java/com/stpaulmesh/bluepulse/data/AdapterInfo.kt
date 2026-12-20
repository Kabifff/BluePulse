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
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

data class AdapterFact(val label: String, val value: String, val supported: Boolean? = null)

/** What this phone's Bluetooth chip and Android version can do. */
object AdapterInfo {

    @SuppressLint("MissingPermission", "HardwareIds")
    fun read(context: Context): List<AdapterFact> {
        val pm = context.packageManager
        val a: BluetoothAdapter = ScanManager.bluetoothAdapter
            ?: return listOf(AdapterFact("Bluetooth", "Not available on this device", false))
        val facts = mutableListOf<AdapterFact>()
        fun yesNo(label: String, value: Boolean?) {
            facts += AdapterFact(label, when (value) { true -> "Yes"; false -> "No"; null -> "Unknown" }, value)
        }

        facts += AdapterFact("State", stateLabel(runCatching { a.state }.getOrDefault(-1)))
        facts += AdapterFact("Name", runCatching { a.name }.getOrNull() ?: "Hidden (grant Nearby devices)")
        facts += AdapterFact("Visibility", scanModeLabel(runCatching { a.scanMode }.getOrDefault(-1)))
        facts += AdapterFact("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        facts += AdapterFact("Phone", "${Build.MANUFACTURER} ${Build.MODEL}")
        facts += AdapterFact("Bluetooth version (estimate)", estimateVersion(a))
        facts += AdapterFact("Paired devices", runCatching { a.bondedDevices.size.toString() }.getOrDefault("—"))

        yesNo("Classic Bluetooth", pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH))
        yesNo("Bluetooth Low Energy", pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE))
        yesNo("LE 2M PHY (Bluetooth 5 speed)", runCatching { a.isLe2MPhySupported }.getOrNull())
        yesNo("LE Coded PHY (Bluetooth 5 long range)", runCatching { a.isLeCodedPhySupported }.getOrNull())
        yesNo("LE extended advertising", runCatching { a.isLeExtendedAdvertisingSupported }.getOrNull())
        yesNo("LE periodic advertising", runCatching { a.isLePeriodicAdvertisingSupported }.getOrNull())
        runCatching { a.leMaximumAdvertisingDataLength }.getOrNull()?.let {
            facts += AdapterFact("Max advertising data", "$it bytes")
        }
        yesNo("Multiple advertisements", runCatching { a.isMultipleAdvertisementSupported }.getOrNull())
        yesNo("Scan filters in hardware", runCatching { a.isOffloadedFilteringSupported }.getOrNull())
        yesNo("Batched scanning in hardware", runCatching { a.isOffloadedScanBatchingSupported }.getOrNull())
        if (Build.VERSION.SDK_INT >= 33) {
            yesNo("LE Audio", runCatching { a.isLeAudioSupported == BluetoothStatusCodes.FEATURE_SUPPORTED }.getOrNull())
            yesNo("LE Audio broadcast (Auracast) source", runCatching { a.isLeAudioBroadcastSourceSupported == BluetoothStatusCodes.FEATURE_SUPPORTED }.getOrNull())
            yesNo("LE Audio broadcast (Auracast) assistant", runCatching { a.isLeAudioBroadcastAssistantSupported == BluetoothStatusCodes.FEATURE_SUPPORTED }.getOrNull())
        }
        yesNo("Phone as keyboard / mouse (HID device)", Build.VERSION.SDK_INT >= 28)
        yesNo("Companion device pairing", pm.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP))
        return facts
    }

    /** The chip's version isn't exposed; infer the minimum from the features it reports. */
    private fun estimateVersion(a: BluetoothAdapter): String {
        val leAudio = Build.VERSION.SDK_INT >= 33 &&
            runCatching { a.isLeAudioSupported == BluetoothStatusCodes.FEATURE_SUPPORTED }.getOrDefault(false)
        val bt5 = runCatching { a.isLe2MPhySupported || a.isLeCodedPhySupported || a.isLeExtendedAdvertisingSupported }
            .getOrDefault(false)
        return when {
            leAudio -> "5.2 or newer"
            bt5 -> "5.0 or newer"
            else -> "4.x (or 5 without optional features)"
        }
    }

    fun stateLabel(state: Int): String = when (state) {
        BluetoothAdapter.STATE_ON -> "On"
        BluetoothAdapter.STATE_OFF -> "Off"
        BluetoothAdapter.STATE_TURNING_ON -> "Turning on"
        BluetoothAdapter.STATE_TURNING_OFF -> "Turning off"
        else -> "Unknown"
    }

    fun scanModeLabel(mode: Int): String = when (mode) {
        BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE -> "Discoverable"
        BluetoothAdapter.SCAN_MODE_CONNECTABLE -> "Connectable, not discoverable"
        BluetoothAdapter.SCAN_MODE_NONE -> "Hidden"
        else -> "Unknown"
    }
}
