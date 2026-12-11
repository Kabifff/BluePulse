/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.advertiser

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.os.ParcelUuid
import java.util.UUID

class VirtualPeripheralSimulator(private val bluetoothAdapter: BluetoothAdapter?) {

    private val advertiser: BluetoothLeAdvertiser?
        get() = bluetoothAdapter?.bluetoothLeAdvertiser

    private var currentCallback: AdvertiseCallback? = null

    val isAdvertising: Boolean get() = currentCallback != null

    /**
     * Starts a connectable test beacon. The service UUID goes in the advertisement and the
     * phone's Bluetooth name goes in the scan response, so a long phone name can't push the
     * packet past the 31-byte limit.
     */
    @SuppressLint("MissingPermission")
    fun startAdvertisingBeacon(serviceUuid: UUID, deviceName: String, onResult: (Boolean, String?) -> Unit) {
        val adv = advertiser
        if (bluetoothAdapter?.isEnabled != true || adv == null) {
            onResult(false, "Bluetooth is off, or this phone can't act as a BLE peripheral.")
            return
        }
        stopAdvertising()

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .build()

        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(serviceUuid))
            .build()

        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()

        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                onResult(true, "Virtual beacon active: $deviceName")
            }

            override fun onStartFailure(errorCode: Int) {
                currentCallback = null
                onResult(false, advertiseErrorText(errorCode))
            }
        }

        currentCallback = callback
        runCatching { adv.startAdvertising(settings, data, scanResponse, callback) }
            .onFailure {
                currentCallback = null
                onResult(false, it.message ?: "Advertising could not start.")
            }
    }

    @SuppressLint("MissingPermission")
    fun stopAdvertising() {
        currentCallback?.let {
            runCatching { advertiser?.stopAdvertising(it) }
            currentCallback = null
        }
    }

    private fun advertiseErrorText(code: Int): String = when (code) {
        AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "Advertisement is too large (shorten the phone's Bluetooth name)."
        AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "Too many apps are advertising right now."
        AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "The beacon is already running."
        AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR -> "The Bluetooth stack reported an internal error."
        AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "This phone doesn't support BLE advertising."
        else -> "Advertising failed with error code $code"
    }
}
