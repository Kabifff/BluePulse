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
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import com.stpaulmesh.bluepulse.domain.AppleEarbuds
import com.stpaulmesh.bluepulse.domain.EarAction
import com.stpaulmesh.bluepulse.domain.EarDetector
import com.stpaulmesh.bluepulse.domain.EarbudsReading
import com.stpaulmesh.bluepulse.domain.EarbudsSelector
import com.stpaulmesh.bluepulse.service.EarbudsNotifier
import com.stpaulmesh.bluepulse.service.EarbudsScanReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Follows your AirPods or Beats: their batteries, charging and in-ear state. Readings come from
 * the live scan while Blue Pulse is scanning, and from a background scan that Android runs for
 * Blue Pulse while the earbuds are connected and the battery popup or ear detection is on (started
 * from the Bluetooth connect broadcast, so it works with the app closed).
 */
object EarbudsMonitor {
    private lateinit var appContext: Context
    private lateinit var settings: SettingsStore

    private val selector = EarbudsSelector()
    private val detector = EarDetector()
    private var lastShown: EarbudsReading? = null

    private val _reading = MutableStateFlow<EarbudsReading?>(null)
    /** The latest reading of your earbuds, or null when none are near. */
    val reading: StateFlow<EarbudsReading?> = _reading

    private val _connectedName = MutableStateFlow<String?>(null)
    /** Name of the AirPods / Beats connected to this phone, if any. */
    val connectedName: StateFlow<String?> = _connectedName

    /** The connected pair's address: its name can't be read any more once Bluetooth is off. */
    private var connectedAddress: String? = null

    /** The scan mode the background scan was started with by this process, or null when it isn't running. */
    private var scanMode: Int? = null
    /** Whether the Earbuds screen is open, which looks for earbuds even when none are connected. */
    private var looking = false

    /** Hears every reading of the connected pair (the battery log). */
    var onReading: ((EarbudsReading) -> Unit)? = null

    fun init(context: Context, settingsStore: SettingsStore) {
        appContext = context.applicationContext
        settings = settingsStore
        // The background scan can start a fresh app process, so the connection is remembered on disk.
        // It doesn't outlive a restart of the phone, which drops the link without a broadcast.
        val p = prefs()
        val sameBoot = p.getInt(KEY_BOOT, -1) == bootCount()
        _connectedName.value = if (sameBoot) p.getString(KEY_NAME, null) else null
        connectedAddress = if (sameBoot) p.getString(KEY_ADDRESS, null) else null
    }

    private fun prefs() = appContext.getSharedPreferences("bluepulse_earbuds", Context.MODE_PRIVATE)

    private fun bootCount(): Int = Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private fun setConnected(address: String?, name: String?) {
        connectedAddress = address
        _connectedName.value = name
        prefs().edit().putString(KEY_ADDRESS, address).putString(KEY_NAME, name).putInt(KEY_BOOT, bootCount()).apply()
    }

    private const val KEY_NAME = "connected_name"
    private const val KEY_ADDRESS = "connected_address"
    private const val KEY_BOOT = "boot_count"

    /** Names Apple and Beats audio products use; anything else isn't worth a background scan. */
    fun looksLikeAppleAudio(name: String?): Boolean {
        val n = name?.lowercase() ?: return false
        return "airpods" in n || "beats" in n
    }

    /** Called with Apple manufacturer data from any scan. */
    @Synchronized
    fun onAdvertisement(appleData: ByteArray?, rssi: Int, timeMs: Long = System.currentTimeMillis()) {
        if (!::appContext.isInitialized) return
        val r = AppleEarbuds.decode(appleData, rssi, timeMs) ?: return
        if (!selector.offer(r)) return
        _reading.value = r

        // Without a connected pair this may well be a stranger's: only show it on the Earbuds screen.
        val name = _connectedName.value ?: return
        onReading?.invoke(r)
        if (settings.earbudsPopup.value && !r.sameValuesAs(lastShown)) {
            lastShown = r
            EarbudsNotifier.show(appContext, r, name)
        }
        if (settings.earDetection.value && !r.isHeadphones) {
            val audio = appContext.getSystemService(AudioManager::class.java) ?: return
            when (detector.update(r.inEarCount, timeMs, audio.isMusicActive)) {
                EarAction.PAUSE -> audio.pressMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                EarAction.RESUME -> audio.pressMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                EarAction.NONE -> Unit
            }
        }
    }

    /** From the Bluetooth connect broadcast. */
    @Synchronized
    fun onAudioDeviceConnected(address: String, name: String?) {
        if (!::appContext.isInitialized || !looksLikeAppleAudio(name)) return
        setConnected(address, name)
        forgetReading() // it may be of someone else's pair
        scanMode = null // Android drops scans when Bluetooth goes off, so start afresh
        updateBackgroundScan()
    }

    /** From the Bluetooth disconnect broadcast. */
    @Synchronized
    fun onAudioDeviceDisconnected(address: String) {
        if (!::appContext.isInitialized || address != connectedAddress) return
        setConnected(null, null)
        forgetReading()
        updateBackgroundScan()
        EarbudsNotifier.cancel(appContext)
    }

    private fun forgetReading() {
        _reading.value = null
        selector.clear()
        detector.reset()
        lastShown = null
    }

    /** The Earbuds screen opened or closed. */
    @Synchronized
    fun setLooking(on: Boolean) {
        looking = on
        updateBackgroundScan()
    }

    /** Called for each batch from the background scan, which can be left over from a process that was killed. */
    @Synchronized
    fun onBackgroundResults() {
        if (::appContext.isInitialized && scanMode == null) updateBackgroundScan()
    }

    /**
     * Starts, stops or changes the background scan Android keeps running for us (filtered to
     * AirPods/Beats messages) to match what's needed now. Call it when a setting changes.
     */
    @SuppressLint("MissingPermission")
    @Synchronized
    fun updateBackgroundScan() {
        val connected = connectedAddress != null
        val wanted = when {
            looking || (connected && settings.earDetection.value) -> ScanSettings.SCAN_MODE_LOW_LATENCY
            connected && settings.earbudsPopup.value -> ScanSettings.SCAN_MODE_LOW_POWER
            else -> null
        }
        if (wanted != null && wanted == scanMode) return
        scanMode = null
        val scanner = appContext.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
        runCatching { scanner?.stopScan(scanIntent()) }
        if (wanted == null) {
            forgetReading()
            return
        }
        if (scanner == null) return
        val filter = ScanFilter.Builder()
            .setManufacturerData(AppleEarbuds.APPLE_COMPANY_ID, byteArrayOf(0x07), byteArrayOf(0xFF.toByte()))
            .build()
        val scanSettings = ScanSettings.Builder().setScanMode(wanted).build()
        val started = runCatching { scanner.startScan(listOf(filter), scanSettings, scanIntent()) == 0 }
            .onFailure { Log.w("EarbudsMonitor", "Couldn't start the background scan", it) }
            .getOrDefault(false)
        if (started) scanMode = wanted
    }

    private fun scanIntent(): PendingIntent {
        // Mutable: Android adds the scan results to it.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(appContext, 71, Intent(appContext, EarbudsScanReceiver::class.java), flags)
    }
}
