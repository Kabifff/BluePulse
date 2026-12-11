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
import com.stpaulmesh.bluepulse.decoder.BeaconParser
import java.nio.ByteBuffer
import java.util.UUID

enum class BeaconFormat(val label: String) {
    CUSTOM("Connectable test device"),
    IBEACON("iBeacon"),
    ALTBEACON("AltBeacon"),
    EDDYSTONE_UID("Eddystone-UID"),
    EDDYSTONE_URL("Eddystone-URL")
}

data class BeaconConfig(
    val format: BeaconFormat,
    val uuid: UUID,
    val major: Int = 1,
    val minor: Int = 1,
    /** Expected RSSI at 1 m (iBeacon/AltBeacon) or Tx power at 0 m (Eddystone). */
    val power: Int = -59,
    val url: String = "https://stpaulmesh.com"
)

class VirtualPeripheralSimulator(private val bluetoothAdapter: BluetoothAdapter?) {

    private val advertiser: BluetoothLeAdvertiser?
        get() = bluetoothAdapter?.bluetoothLeAdvertiser

    private var currentCallback: AdvertiseCallback? = null

    val isAdvertising: Boolean get() = currentCallback != null

    /** Backwards-compatible: a connectable device advertising one service UUID. */
    fun startAdvertisingBeacon(serviceUuid: UUID, deviceName: String, onResult: (Boolean, String?) -> Unit) =
        start(BeaconConfig(BeaconFormat.CUSTOM, serviceUuid), deviceName, onResult)

    @SuppressLint("MissingPermission")
    fun start(config: BeaconConfig, deviceName: String, onResult: (Boolean, String?) -> Unit) {
        val adv = advertiser
        if (bluetoothAdapter?.isEnabled != true || adv == null) {
            onResult(false, "Bluetooth is off, or this phone can't act as a BLE peripheral.")
            return
        }
        stopAdvertising()

        val built = runCatching { build(config) }.getOrElse {
            onResult(false, it.message ?: "Invalid beacon settings.")
            return
        }
        val (data, scanResponse) = built

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(config.format == BeaconFormat.CUSTOM)
            .build()

        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                val what = if (config.format == BeaconFormat.CUSTOM) deviceName else config.format.label
                onResult(true, "Broadcasting $what")
            }

            override fun onStartFailure(errorCode: Int) {
                currentCallback = null
                onResult(false, advertiseErrorText(errorCode))
            }
        }

        currentCallback = callback
        runCatching {
            if (scanResponse != null) adv.startAdvertising(settings, data, scanResponse, callback)
            else adv.startAdvertising(settings, data, callback)
        }.onFailure {
            currentCallback = null
            onResult(false, it.message ?: "Advertising could not start.")
        }
    }

    private fun build(c: BeaconConfig): Pair<AdvertiseData, AdvertiseData?> {
        require(c.major in 0..65535 && c.minor in 0..65535) { "Major and minor must be 0–65535." }
        require(c.power in -127..20) { "Power must be between -127 and 20 dBm." }
        val uuidBytes = ByteBuffer.allocate(16).putLong(c.uuid.mostSignificantBits).putLong(c.uuid.leastSignificantBits).array()
        val eddystone = ParcelUuid.fromString("0000FEAA-0000-1000-8000-00805F9B34FB")
        return when (c.format) {
            BeaconFormat.CUSTOM -> AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceUuid(ParcelUuid(c.uuid))
                .build() to AdvertiseData.Builder().setIncludeDeviceName(true).build()

            BeaconFormat.IBEACON -> {
                val payload = ByteBuffer.allocate(23)
                    .put(0x02).put(0x15).put(uuidBytes)
                    .putShort(c.major.toShort()).putShort(c.minor.toShort()).put(c.power.toByte())
                    .array()
                AdvertiseData.Builder().addManufacturerData(0x004C, payload).build() to null
            }

            BeaconFormat.ALTBEACON -> {
                val payload = ByteBuffer.allocate(24)
                    .put(0xBE.toByte()).put(0xAC.toByte()).put(uuidBytes)
                    .putShort(c.major.toShort()).putShort(c.minor.toShort())
                    .put(c.power.toByte()).put(0x00)
                    .array()
                AdvertiseData.Builder().addManufacturerData(0x0118, payload).build() to null
            }

            BeaconFormat.EDDYSTONE_UID -> {
                // Namespace = first 10 bytes of the UUID, instance = last 6 bytes.
                val frame = ByteBuffer.allocate(20)
                    .put(0x00).put(c.power.toByte()).put(uuidBytes, 0, 10).put(uuidBytes, 10, 6)
                    .put(0x00).put(0x00)
                    .array()
                AdvertiseData.Builder().addServiceUuid(eddystone).addServiceData(eddystone, frame).build() to null
            }

            BeaconFormat.EDDYSTONE_URL -> {
                val encoded = BeaconParser.encodeUrl(c.url)
                    ?: throw IllegalArgumentException("URL too long or unsupported. Use http(s):// and keep it short (e.g. a link shortener).")
                val frame = byteArrayOf(0x10, c.power.toByte()) + encoded
                AdvertiseData.Builder().addServiceUuid(eddystone).addServiceData(eddystone, frame).build() to null
            }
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
        AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "Advertisement is too large (shorten the phone's Bluetooth name or the URL)."
        AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "Too many apps are advertising right now."
        AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "The beacon is already running."
        AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR -> "The Bluetooth stack reported an internal error."
        AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "This phone doesn't support BLE advertising."
        else -> "Advertising failed with error code $code"
    }
}
