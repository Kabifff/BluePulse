/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.ui

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGattCharacteristic
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stpaulmesh.bluepulse.BluePulseApp
import com.stpaulmesh.bluepulse.advertiser.BeaconConfig
import com.stpaulmesh.bluepulse.advertiser.VirtualPeripheralSimulator
import com.stpaulmesh.bluepulse.audio.SignalAudioRadarGenerator
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.Favorite
import com.stpaulmesh.bluepulse.data.GattInspectorRepository
import com.stpaulmesh.bluepulse.data.RadioKind
import com.stpaulmesh.bluepulse.data.RssiPoint
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.data.TrackerHistoryEntry
import com.stpaulmesh.bluepulse.data.WifiScanner
import com.stpaulmesh.bluepulse.data.WifiState
import com.stpaulmesh.bluepulse.domain.BleEmitter
import com.stpaulmesh.bluepulse.domain.InterferenceSourceAnalyzer
import com.stpaulmesh.bluepulse.domain.InterferenceReport
import com.stpaulmesh.bluepulse.domain.SourcesReport
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.export.ScanDataCsvExporter
import com.stpaulmesh.bluepulse.service.BleBackgroundService
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.io.File

data class UiState(
    val isScanning: Boolean = false,
    val classicScanning: Boolean = false,
    val devices: List<DeviceRecord> = emptyList(),
    val interferenceReport: InterferenceReport? = null,
    val followerAlerts: List<TrackerAlert> = emptyList(),
    val error: String? = null,
    val autoReconnectEnabled: Boolean = false
)

data class BeaconStatus(val active: Boolean = false, val message: String? = null)

class MainViewModel(private val app: Application) : AndroidViewModel(app) {

    private val settings = (app as BluePulseApp).settings
    private val beacon = VirtualPeripheralSimulator(ScanManager.bluetoothAdapter)
    private val audio = SignalAudioRadarGenerator()
    private val exporter = ScanDataCsvExporter(app)
    val gatt = GattInspectorRepository(app)

    val themeMode: StateFlow<ThemeMode> = settings.themeMode
    val dynamicColor: StateFlow<Boolean> = settings.dynamicColor
    val alertFavorites: StateFlow<Boolean> = settings.alertFavorites
    val alertNewDevices: StateFlow<Boolean> = settings.alertNewDevices
    val favorites: StateFlow<Map<String, Favorite>> = settings.favorites
    val trackerHistory: StateFlow<List<TrackerHistoryEntry>> = ScanManager.trackerHistory.history

    val uiState: StateFlow<UiState> = combine(ScanManager.state, settings.autoReconnect) { s, reconnect ->
        UiState(
            isScanning = s.isScanning,
            classicScanning = s.classicScanning,
            devices = s.devices,
            interferenceReport = s.report,
            followerAlerts = s.followerAlerts,
            error = s.error,
            autoReconnectEnabled = reconnect
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    // Interference sources: Bluetooth devices, Wi-Fi networks and reception drops, ranked.
    private val sourceAnalyzer = InterferenceSourceAnalyzer()
    val wifiState: StateFlow<WifiState> = WifiScanner.state
    private val everySecond = flow {
        while (true) {
            emit(Unit)
            delay(1_000)
        }
    }
    val interference: StateFlow<SourcesReport?> = combine(ScanManager.state, WifiScanner.state, everySecond) { s, w, _ ->
        val now = System.currentTimeMillis()
        val bluetooth = s.devices.filter {
            !it.isTrusted && now - it.lastSeenMs <= if (it.kind == RadioKind.CLASSIC) 120_000 else 15_000
        }.map {
            BleEmitter(
                address = it.address,
                name = it.nickname?.takeIf { n -> n.isNotBlank() } ?: it.name?.takeIf { n -> n.isNotBlank() }
                    ?: if (it.trackerType.isTracker) it.trackerType.label else "Unnamed device …${it.address.takeLast(5)}",
                rssi = it.rssi,
                advIntervalMs = it.advIntervalMs,
                classic = it.kind == RadioKind.CLASSIC,
                maker = it.companyName
            )
        }
        sourceAnalyzer.analyze(bluetooth, w.aps, w.own, ScanManager.receptionHistory(), now)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Wi-Fi scanning runs only while a screen that needs it is open. */
    fun acquireWifi(fast: Boolean) = WifiScanner.acquire(fast)
    fun releaseWifi(fast: Boolean) = WifiScanner.release(fast)
    fun refreshWifi() = WifiScanner.refresh()
    fun routerUrl(): String? = WifiScanner.routerAddress()?.let { "http://$it" }
    fun receptionHistory() = ScanManager.receptionHistory()

    private val _beaconStatus = MutableStateFlow(BeaconStatus())
    val beaconStatus: StateFlow<BeaconStatus> = _beaconStatus

    // Scanning
    fun startScanning() = BleBackgroundService.start(app)
    fun stopScanning() = BleBackgroundService.stop(app)
    fun clearDevices() = ScanManager.clear()
    fun startClassicScan(): Boolean = ScanManager.startClassicDiscovery()
    fun toggleAutoReconnect(enabled: Boolean) = settings.setAutoReconnect(enabled)
    fun setTrusted(address: String, trusted: Boolean) = ScanManager.setTrusted(address, trusted)
    fun exportCsv(): File? = exporter.exportToCsv(uiState.value.devices)
    fun rssiHistory(address: String): List<RssiPoint> = ScanManager.rssiHistory(address)

    // Favorites
    fun setFavorite(address: String, favorite: Boolean) = ScanManager.setFavorite(address, favorite)
    fun rename(address: String, nickname: String?) {
        if (nickname.isNullOrBlank() && settings.favorite(address) == null) return
        ScanManager.rename(address, nickname)
    }

    // Trackers
    fun clearTrackerHistory() = ScanManager.trackerHistory.clear()

    // Pairing
    @SuppressLint("MissingPermission")
    fun bondState(address: String): Int =
        runCatching { ScanManager.bluetoothAdapter?.getRemoteDevice(address)?.bondState }.getOrNull() ?: BluetoothDevice.BOND_NONE

    @SuppressLint("MissingPermission")
    fun pair(address: String): Boolean =
        runCatching { ScanManager.bluetoothAdapter?.getRemoteDevice(address)?.createBond() == true }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun pairedDevices(): List<PairedDevice> = runCatching {
        ScanManager.bluetoothAdapter?.bondedDevices.orEmpty().map {
            PairedDevice(it.name ?: "Unnamed device", it.address, deviceTypeLabel(it.type))
        }.sortedBy { it.name.lowercase() }
    }.getOrDefault(emptyList())

    // Settings
    fun setThemeMode(mode: ThemeMode) = settings.setThemeMode(mode)
    fun setDynamicColor(enabled: Boolean) = settings.setDynamicColor(enabled)
    fun setAlertFavorites(enabled: Boolean) = settings.setAlertFavorites(enabled)
    fun setAlertNewDevices(enabled: Boolean) = settings.setAlertNewDevices(enabled)

    // GATT
    fun connectGatt(address: String) {
        val adapter = ScanManager.bluetoothAdapter ?: return
        gatt.connectAndDiscover(address, adapter, uiState.value.autoReconnectEnabled)
    }
    fun disconnectGatt() = gatt.disconnect()
    fun readCharacteristic(c: BluetoothGattCharacteristic) = gatt.read(c)
    fun writeCharacteristic(c: BluetoothGattCharacteristic, value: ByteArray) = gatt.write(c, value)
    fun setNotify(c: BluetoothGattCharacteristic, enable: Boolean) = gatt.setNotify(c, enable)

    // Audio finder
    fun playTone(rssi: Int) = audio.startPitchToneForRssi(rssi)
    fun stopTone() = audio.stopTone()

    // Virtual beacon
    @SuppressLint("MissingPermission")
    fun phoneBluetoothName(): String =
        runCatching { ScanManager.bluetoothAdapter?.name }.getOrNull() ?: "this phone"

    fun startBeacon(config: BeaconConfig) {
        beacon.start(config, phoneBluetoothName()) { ok, message ->
            _beaconStatus.value = BeaconStatus(ok, message)
        }
    }

    fun beaconError(message: String) {
        _beaconStatus.value = BeaconStatus(false, message)
    }

    fun stopBeacon() {
        beacon.stopAdvertising()
        _beaconStatus.value = BeaconStatus(false, "Stopped.")
    }

    override fun onCleared() {
        gatt.disconnect()
        beacon.stopAdvertising()
        audio.stopTone()
        super.onCleared()
    }
}
