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
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A bonded (paired) device as the device manager shows it. */
data class PairedDeviceInfo(
    val address: String,
    val name: String,
    val type: String,
    val category: String,
    /** True when any link (classic or LE) is up right now. */
    val connected: Boolean,
    /** Audio and other profiles connected right now, e.g. "Media audio", "Calls". */
    val profiles: List<String>,
    /** 0-100 when the device reports it to Android, otherwise null. */
    val batteryPercent: Int?,
    /** e.g. "AAC • 44.1 kHz • 16-bit", when Android exposes it. */
    val codec: String?,
    val isAudio: Boolean
)

/**
 * Lists paired devices with their live status: link up/down, connected profiles, battery level
 * (from the headset's HFP/BLE battery report) and the A2DP codec in use. Also connects or
 * disconnects audio and removes pairings.
 *
 * Some of this information is only reachable through Android APIs that are hidden from
 * ordinary apps; those calls are made defensively and simply return nothing where the phone
 * doesn't allow them.
 */
class PairedDeviceManager(private val context: Context) {

    private val proxies = HashMap<Int, BluetoothProfile>()
    private var isOpen = false
    private val _devices = MutableStateFlow<List<PairedDeviceInfo>>(emptyList())
    val devices: StateFlow<List<PairedDeviceInfo>> = _devices

    private val adapter: BluetoothAdapter? get() = ScanManager.bluetoothAdapter

    private val profileIds: List<Int> = buildList {
        add(BluetoothProfile.A2DP)
        add(BluetoothProfile.HEADSET)
        if (Build.VERSION.SDK_INT >= 29) add(BluetoothProfile.HEARING_AID)
        if (Build.VERSION.SDK_INT >= 33) add(BluetoothProfile.LE_AUDIO)
    }

    /** Opens the profile proxies (asynchronous), then refreshes as each one arrives. */
    fun open() {
        val a = adapter ?: return
        val missing = synchronized(proxies) {
            isOpen = true
            profileIds.filterNot { it in proxies }
        }
        missing.forEach { id ->
            runCatching {
                a.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        // Android may answer after close(); keeping that proxy would leak it.
                        val keep = synchronized(proxies) { isOpen.also { if (it) proxies[profile] = proxy } }
                        if (keep) refresh() else runCatching { a.closeProfileProxy(profile, proxy) }
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        synchronized(proxies) { proxies.remove(profile) }
                    }
                }, id)
            }
        }
        refresh()
    }

    fun close() {
        val a = adapter
        synchronized(proxies) {
            isOpen = false
            proxies.forEach { (id, p) -> runCatching { a?.closeProfileProxy(id, p) } }
            proxies.clear()
        }
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        val bonded = runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        val snapshot = synchronized(proxies) { proxies.toMap() }
        _devices.value = bonded.map { d ->
            val profiles = snapshot.mapNotNull { (id, proxy) ->
                val on = runCatching { proxy.getConnectionState(d) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
                if (on) profileLabel(id) else null
            }
            val major = runCatching { d.bluetoothClass?.majorDeviceClass }.getOrNull()
            val isAudio = major == BluetoothClass.Device.Major.AUDIO_VIDEO ||
                runCatching { d.bluetoothClass?.hasService(BluetoothClass.Service.AUDIO) }.getOrNull() == true
            PairedDeviceInfo(
                address = d.address,
                name = runCatching { (if (Build.VERSION.SDK_INT >= 30) d.alias else null) ?: d.name }.getOrNull() ?: "Unnamed device",
                type = typeLabel(runCatching { d.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_UNKNOWN)),
                category = major?.let { majorClassLabel(it) } ?: "Unknown",
                connected = profiles.isNotEmpty() || hiddenIsConnected(d) == true,
                profiles = profiles,
                batteryPercent = hiddenBatteryLevel(d),
                codec = snapshot[BluetoothProfile.A2DP]?.let { codecOf(it, d) },
                isAudio = isAudio || profiles.isNotEmpty()
            )
        }.sortedWith(compareByDescending<PairedDeviceInfo> { it.connected }.thenBy { it.name.lowercase() })
    }

    /** Asks Android to connect (or disconnect) the device's media and call audio. */
    fun setAudioConnected(address: String, connect: Boolean): Boolean {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return false
        val snapshot = synchronized(proxies) { proxies.toMap() }
        val method = if (connect) "connect" else "disconnect"
        val ok = listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET).mapNotNull { snapshot[it] }.map { proxy ->
            runCatching {
                proxy.javaClass.getMethod(method, BluetoothDevice::class.java).invoke(proxy, device) as? Boolean ?: false
            }.getOrDefault(false)
        }
        return ok.any { it }
    }

    /** Removes the pairing. Uses a hidden Android call, so it may be refused on some phones. */
    fun unpair(address: String): Boolean {
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: return false
        return runCatching { device.javaClass.getMethod("removeBond").invoke(device) as? Boolean ?: false }
            .getOrDefault(false)
            .also { if (it) refresh() }
    }

    private fun hiddenBatteryLevel(d: BluetoothDevice): Int? = runCatching {
        (d.javaClass.getMethod("getBatteryLevel").invoke(d) as? Int)?.takeIf { it in 0..100 }
    }.getOrNull()

    private fun hiddenIsConnected(d: BluetoothDevice): Boolean? = runCatching {
        d.javaClass.getMethod("isConnected").invoke(d) as? Boolean
    }.getOrNull()

    private fun codecOf(a2dp: BluetoothProfile, d: BluetoothDevice): String? = runCatching {
        val status = a2dp.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java).invoke(a2dp, d) ?: return null
        val config = status.javaClass.getMethod("getCodecConfig").invoke(status) ?: return null
        val type = config.javaClass.getMethod("getCodecType").invoke(config) as Int
        val rate = config.javaClass.getMethod("getSampleRate").invoke(config) as Int
        val bits = config.javaClass.getMethod("getBitsPerSample").invoke(config) as Int
        describeCodec(type, rate, bits)
    }.getOrNull()

    companion object {
        fun profileLabel(id: Int): String = when (id) {
            BluetoothProfile.A2DP -> "Media audio"
            BluetoothProfile.HEADSET -> "Calls"
            21 -> "Hearing aid" // BluetoothProfile.HEARING_AID
            22 -> "LE Audio" // BluetoothProfile.LE_AUDIO
            else -> "Profile $id"
        }

        /** Codec constants from android.bluetooth.BluetoothCodecConfig. */
        fun codecName(type: Int): String = when (type) {
            0 -> "SBC"
            1 -> "AAC"
            2 -> "aptX"
            3 -> "aptX HD"
            4 -> "LDAC"
            5 -> "LC3"
            6 -> "Opus"
            else -> "Codec $type"
        }

        /** Sample-rate and bit-depth fields are bit flags in BluetoothCodecConfig. */
        fun describeCodec(type: Int, sampleRateFlag: Int, bitsFlag: Int): String {
            val rate = when (sampleRateFlag) {
                0x1 -> "44.1 kHz"
                0x2 -> "48 kHz"
                0x4 -> "88.2 kHz"
                0x8 -> "96 kHz"
                0x10 -> "176.4 kHz"
                0x20 -> "192 kHz"
                else -> null
            }
            val bits = when (bitsFlag) {
                0x1 -> "16-bit"
                0x2 -> "24-bit"
                0x4 -> "32-bit"
                else -> null
            }
            return listOfNotNull(codecName(type), rate, bits).joinToString(" • ")
        }

        fun typeLabel(type: Int): String = when (type) {
            BluetoothDevice.DEVICE_TYPE_LE -> "Bluetooth LE"
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Classic"
            BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual mode"
            else -> "Unknown type"
        }

        fun majorClassLabel(major: Int): String = when (major) {
            BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio / video"
            BluetoothClass.Device.Major.COMPUTER -> "Computer"
            BluetoothClass.Device.Major.PHONE -> "Phone"
            BluetoothClass.Device.Major.PERIPHERAL -> "Keyboard / mouse / peripheral"
            BluetoothClass.Device.Major.WEARABLE -> "Wearable"
            BluetoothClass.Device.Major.HEALTH -> "Health"
            BluetoothClass.Device.Major.IMAGING -> "Printer / camera"
            BluetoothClass.Device.Major.NETWORKING -> "Network access point"
            BluetoothClass.Device.Major.TOY -> "Toy"
            BluetoothClass.Device.Major.UNCATEGORIZED -> "Uncategorized"
            else -> "Other"
        }
    }
}
