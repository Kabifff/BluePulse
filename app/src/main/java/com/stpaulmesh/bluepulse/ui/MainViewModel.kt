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
import android.bluetooth.BluetoothGattCharacteristic
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stpaulmesh.bluepulse.BluePulseApp
import com.stpaulmesh.bluepulse.advertiser.VirtualPeripheralSimulator
import com.stpaulmesh.bluepulse.audio.SignalAudioRadarGenerator
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.GattInspectorRepository
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.domain.InterferenceReport
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.export.ScanDataCsvExporter
import com.stpaulmesh.bluepulse.service.BleBackgroundService
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.io.File
import java.util.UUID

data class UiState(
    val isScanning: Boolean = false,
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

    val uiState: StateFlow<UiState> = combine(ScanManager.state, settings.autoReconnect) { s, reconnect ->
        UiState(
            isScanning = s.isScanning,
            devices = s.devices,
            interferenceReport = s.report,
            followerAlerts = s.followerAlerts,
            error = s.error,
            autoReconnectEnabled = reconnect
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    private val _beaconStatus = MutableStateFlow(BeaconStatus())
    val beaconStatus: StateFlow<BeaconStatus> = _beaconStatus

    // Scanning
    fun startScanning() = BleBackgroundService.start(app)
    fun stopScanning() = BleBackgroundService.stop(app)
    fun clearDevices() = ScanManager.clear()
    fun toggleAutoReconnect(enabled: Boolean) = settings.setAutoReconnect(enabled)
    fun setTrusted(address: String, trusted: Boolean) = ScanManager.setTrusted(address, trusted)
    fun exportCsv(): File? = exporter.exportToCsv(uiState.value.devices)

    // Settings
    fun setThemeMode(mode: ThemeMode) = settings.setThemeMode(mode)
    fun setDynamicColor(enabled: Boolean) = settings.setDynamicColor(enabled)

    // GATT
    fun connectGatt(address: String) {
        val adapter = ScanManager.bluetoothAdapter ?: return
        gatt.connectAndDiscover(address, adapter, uiState.value.autoReconnectEnabled)
    }
    fun disconnectGatt() = gatt.disconnect()
    fun readCharacteristic(c: BluetoothGattCharacteristic) = gatt.read(c)
    fun writeCharacteristic(c: BluetoothGattCharacteristic, value: ByteArray) = gatt.write(c, value)

    // Audio radar
    fun playTone(rssi: Int) = audio.startPitchToneForRssi(rssi)
    fun stopTone() = audio.stopTone()

    // Virtual beacon
    @SuppressLint("MissingPermission")
    fun phoneBluetoothName(): String =
        runCatching { ScanManager.bluetoothAdapter?.name }.getOrNull() ?: "this phone"

    fun startBeacon(uuidText: String) {
        val uuid = runCatching { UUID.fromString(uuidText.trim()) }.getOrNull()
        if (uuid == null) {
            _beaconStatus.value = BeaconStatus(false, "That isn't a valid UUID (format: 8-4-4-4-12 hex digits).")
            return
        }
        beacon.startAdvertisingBeacon(uuid, phoneBluetoothName()) { ok, message ->
            _beaconStatus.value = BeaconStatus(ok, message)
        }
    }

    fun stopBeacon() {
        beacon.stopAdvertising()
        _beaconStatus.value = BeaconStatus(false, "Beacon stopped.")
    }

    override fun onCleared() {
        gatt.disconnect()
        beacon.stopAdvertising()
        audio.stopTone()
        super.onCleared()
    }
}
