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
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanResult
import android.content.Context
import com.stpaulmesh.bluepulse.decoder.AdvertisingPacketDecoder
import com.stpaulmesh.bluepulse.decoder.toHex
import com.stpaulmesh.bluepulse.domain.AdvancedInterferenceAnalyzer
import com.stpaulmesh.bluepulse.domain.RssiSample
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.domain.TrackerDetectorEngine
import com.stpaulmesh.bluepulse.service.AlertNotifier
import com.stpaulmesh.bluepulse.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * App-wide scanner. Runs inside the foreground service so monitoring keeps going
 * with the screen off, and publishes a fresh snapshot to the UI once per second.
 */
object ScanManager {
    private const val ACTIVE_WINDOW_MS = 15_000L
    private const val FORGET_AFTER_MS = 60_000L
    private const val WIDGET_MIN_INTERVAL_MS = 15_000L

    private lateinit var appContext: Context
    private lateinit var settings: SettingsStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val records = ConcurrentHashMap<String, DeviceRecord>()
    private val analyzer = AdvancedInterferenceAnalyzer()
    private val trackerEngine = TrackerDetectorEngine()
    private val decoder = AdvertisingPacketDecoder()
    private val followerAlerts = ConcurrentHashMap<String, TrackerAlert>()
    private val notifiedFollowers = mutableSetOf<String>()

    private var scanJob: Job? = null
    private var tickerJob: Job? = null
    private var lastWidgetPush = 0L
    private var lastWidgetKey = ""

    private val _state = MutableStateFlow(ScanState())
    val state: StateFlow<ScanState> = _state

    fun init(context: Context, settingsStore: SettingsStore) {
        appContext = context.applicationContext
        settings = settingsStore
    }

    val bluetoothAdapter: BluetoothAdapter?
        get() = appContext.getSystemService(BluetoothManager::class.java)?.adapter

    @Synchronized
    fun start() {
        if (scanJob?.isActive == true) return
        tickerJob?.cancel()
        _state.update { it.copy(isScanning = true, error = null) }
        scanJob = scope.launch {
            BleScannerRepository(bluetoothAdapter).startScan()
                .catch { e -> _state.update { it.copy(error = e.message ?: "Scan stopped unexpectedly.") } }
                .collect { onResult(it) }
            // The flow only completes on error or stop
            _state.update { it.copy(isScanning = false) }
        }
        tickerJob = scope.launch {
            while (isActive) {
                publish()
                delay(1_000)
            }
        }
    }

    @Synchronized
    fun stop() {
        scanJob?.cancel()
        tickerJob?.cancel()
        scanJob = null
        tickerJob = null
        _state.update { it.copy(isScanning = false) }
        scope.launch { WidgetUpdater.push(appContext, "IDLE", 0, force = true) }
    }

    fun clear() {
        records.clear()
        followerAlerts.clear()
        trackerEngine.reset()
        publish()
    }

    fun setTrusted(address: String, trusted: Boolean) {
        settings.setTrusted(address, trusted)
        records.computeIfPresent(address) { _, r -> r.copy(isTrusted = trusted) }
        publish()
    }

    @SuppressLint("MissingPermission")
    private fun onResult(result: ScanResult) {
        val now = System.currentTimeMillis()
        val address = result.device.address ?: return
        val bytes = result.scanRecord?.bytes
        val parsed = bytes?.let { decoder.decode(it) }
        val name = result.scanRecord?.deviceName
            ?: parsed?.localName
            ?: runCatching { result.device.name }.getOrNull()
        val advertisedTx = result.scanRecord?.txPowerLevel?.takeIf { it != Int.MIN_VALUE }

        val trackerType = trackerEngine.inspect(name, bytes, parsed?.allServiceUuids.orEmpty())
        val alert = trackerEngine.recordSighting(address, trackerType, now)
        if (alert?.isFollowingUser == true) {
            followerAlerts[address] = alert
            if (notifiedFollowers.add(address)) AlertNotifier.trackerFollowing(appContext, alert, name)
        }

        val previous = records[address]
        records[address] = DeviceRecord(
            address = address,
            name = name ?: previous?.name,
            rssi = result.rssi,
            txPower = advertisedTx,
            estimatedDistanceMeters = analyzer.calculateDistance(result.rssi),
            rawHex = bytes?.toHex().orEmpty(),
            trackerType = trackerType,
            firstSeenMs = previous?.firstSeenMs ?: now,
            lastSeenMs = now,
            seenCount = (previous?.seenCount ?: 0) + 1,
            isConnectable = result.isConnectable,
            isTrusted = settings.isTrusted(address),
            possibleFollower = alert?.isFollowingUser == true
        )
    }

    private fun publish() {
        val now = System.currentTimeMillis()
        records.entries.removeIf { now - it.value.lastSeenMs > FORGET_AFTER_MS }

        val snapshot = records.values.sortedByDescending { it.rssi }
        val active = snapshot.filter { !it.isTrusted && now - it.lastSeenMs <= ACTIVE_WINDOW_MS }
        val report = analyzer.analyze(active.map { RssiSample(it.address, it.rssi) }, now)

        _state.update {
            it.copy(
                devices = snapshot,
                report = report,
                followerAlerts = followerAlerts.values.sortedByDescending { a -> a.lastSeenMs }
            )
        }

        if (_state.value.isScanning) {
            val key = "${report.level}:${report.deviceCount}"
            if (key != lastWidgetKey && now - lastWidgetPush >= WIDGET_MIN_INTERVAL_MS) {
                lastWidgetKey = key
                lastWidgetPush = now
                scope.launch { WidgetUpdater.push(appContext, report.level.name, report.deviceCount) }
            }
        }
    }
}
