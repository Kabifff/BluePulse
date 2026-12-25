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
 * the live scan while Blue Pulse is scanning, and from a low-power background scan that Android
 * runs for Blue Pulse while the earbuds are connected (started from the Bluetooth connect
 * broadcast, so it works with the app closed).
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

    private val _backgroundScan = MutableStateFlow(false)
    val backgroundScan: StateFlow<Boolean> = _backgroundScan

    /** Extra listeners (the battery log). */
    var onReading: ((EarbudsReading) -> Unit)? = null

    fun init(context: Context, settingsStore: SettingsStore) {
        appContext = context.applicationContext
        settings = settingsStore
        // The background scan can start a fresh app process, so the connection is remembered on disk.
        _connectedName.value = prefs().getString(KEY_CONNECTED, null)
    }

    private fun prefs() = appContext.getSharedPreferences("bluepulse_earbuds", Context.MODE_PRIVATE)

    private fun setConnected(name: String?) {
        _connectedName.value = name
        prefs().edit().putString(KEY_CONNECTED, name).apply()
    }

    private const val KEY_CONNECTED = "connected_name"

    /** Names Apple and Beats audio products use; anything else isn't worth a background scan. */
    fun looksLikeAppleAudio(name: String?): Boolean {
        val n = name?.lowercase() ?: return false
        return listOf("airpods", "beats", "powerbeats").any { it in n }
    }

    /** Called with Apple manufacturer data from any scan. */
    @Synchronized
    fun onAdvertisement(appleData: ByteArray?, rssi: Int, timeMs: Long = System.currentTimeMillis()) {
        if (!::appContext.isInitialized) return
        val r = AppleEarbuds.decode(appleData, rssi, timeMs) ?: return
        if (!selector.offer(r)) return
        _reading.value = r
        onReading?.invoke(r)

        if (_connectedName.value != null && settings.earbudsPopup.value && !r.sameValuesAs(lastShown)) {
            lastShown = r
            EarbudsNotifier.show(appContext, r, _connectedName.value)
        }
        if (settings.earDetection.value && _connectedName.value != null && !r.isHeadphones) {
            val audio = appContext.getSystemService(AudioManager::class.java) ?: return
            when (detector.update(r.inEarCount, timeMs, audio.isMusicActive)) {
                EarAction.PAUSE -> pressMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PAUSE)
                EarAction.RESUME -> pressMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY)
                EarAction.NONE -> Unit
            }
        }
    }

    private fun pressMediaKey(audio: AudioManager, code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    /** From the Bluetooth connect/disconnect broadcast. */
    fun onAudioDeviceConnected(name: String?) {
        if (!::appContext.isInitialized || !looksLikeAppleAudio(name)) return
        setConnected(name)
        detector.reset()
        lastShown = null
        if (settings.earbudsPopup.value || settings.earDetection.value) startBackgroundScan()
    }

    fun onAudioDeviceDisconnected(name: String?) {
        if (!::appContext.isInitialized || !looksLikeAppleAudio(name) || name != _connectedName.value) return
        setConnected(null)
        detector.reset()
        stopBackgroundScan()
        EarbudsNotifier.cancel(appContext)
    }

    /** The background scan Android keeps running for us, filtered to AirPods/Beats messages. */
    @SuppressLint("MissingPermission")
    @Synchronized
    fun startBackgroundScan(): Boolean {
        val scanner = appContext.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner ?: return false
        val filter = ScanFilter.Builder()
            .setManufacturerData(AppleEarbuds.APPLE_COMPANY_ID, byteArrayOf(0x07), byteArrayOf(0xFF.toByte()))
            .build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        val ok = runCatching { scanner.startScan(listOf(filter), settings, scanIntent()) == 0 }.getOrDefault(false)
        _backgroundScan.value = ok
        return ok
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun stopBackgroundScan() {
        val scanner = appContext.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
        runCatching { scanner?.stopScan(scanIntent()) }
        _backgroundScan.value = false
        selector.clear()
    }

    private fun scanIntent(): PendingIntent {
        // Mutable: Android adds the scan results to it.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(appContext, 71, Intent(appContext, EarbudsScanReceiver::class.java), flags)
    }
}
