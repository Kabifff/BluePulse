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
import com.stpaulmesh.bluepulse.data.AdapterFact
import com.stpaulmesh.bluepulse.data.AdapterInfo
import com.stpaulmesh.bluepulse.data.AudioRule
import com.stpaulmesh.bluepulse.data.ClassicSerialRepository
import com.stpaulmesh.bluepulse.data.ConnectionEvent
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.Favorite
import com.stpaulmesh.bluepulse.data.GattInspectorRepository
import com.stpaulmesh.bluepulse.data.LinkRssiMonitor
import com.stpaulmesh.bluepulse.data.LinkState
import com.stpaulmesh.bluepulse.data.Macro
import com.stpaulmesh.bluepulse.data.PairedDeviceInfo
import com.stpaulmesh.bluepulse.data.PairedDeviceManager
import com.stpaulmesh.bluepulse.data.RadioKind
import com.stpaulmesh.bluepulse.data.RssiPoint
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.data.TrackerHistoryEntry
import com.stpaulmesh.bluepulse.data.TrackerSoundPlayer
import com.stpaulmesh.bluepulse.data.WifiScanner
import com.stpaulmesh.bluepulse.data.WifiState
import com.stpaulmesh.bluepulse.domain.BleEmitter
import com.stpaulmesh.bluepulse.domain.InterferenceSourceAnalyzer
import com.stpaulmesh.bluepulse.domain.InterferenceReport
import com.stpaulmesh.bluepulse.domain.SourcesReport
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.export.ScanDataCsvExporter
import com.stpaulmesh.bluepulse.hid.HidDeviceController
import com.stpaulmesh.bluepulse.service.BleBackgroundService
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import com.stpaulmesh.bluepulse.update.AppUpdater
import com.stpaulmesh.bluepulse.update.UpdateState
import com.stpaulmesh.bluepulse.update.UpdaterProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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
    val classicSerial = ClassicSerialRepository()
    val hid = HidDeviceController(app)
    val pairedManager = PairedDeviceManager(app)
    private val trackerSound = TrackerSoundPlayer(app)
    private val linkMonitor = LinkRssiMonitor(app)
    val linkState: StateFlow<LinkState> = linkMonitor.state
    private val connectionStore = (app as BluePulseApp).connectionHistory
    @Volatile private var ringing = false

    /** Null in the store build (F-Droid / Google Play), which the store keeps up to date. */
    val updater: AppUpdater? = UpdaterProvider.create(app)
    val updateState: StateFlow<UpdateState> = updater?.state ?: MutableStateFlow(UpdateState.Idle)
    val updatesEnabled: StateFlow<Boolean> = settings.updatesEnabled

    val themeMode: StateFlow<ThemeMode> = settings.themeMode
    val dynamicColor: StateFlow<Boolean> = settings.dynamicColor
    val alertFavorites: StateFlow<Boolean> = settings.alertFavorites
    val alertNewDevices: StateFlow<Boolean> = settings.alertNewDevices
    val favorites: StateFlow<Map<String, Favorite>> = settings.favorites
    val trackerHistory: StateFlow<List<TrackerHistoryEntry>> = ScanManager.trackerHistory.history
    val alertLeftBehind: StateFlow<Boolean> = settings.alertLeftBehind
    val macros: StateFlow<List<Macro>> = settings.macros
    val audioRules: StateFlow<Map<String, AudioRule>> = settings.audioRules
    val pairedDevices: StateFlow<List<PairedDeviceInfo>> = pairedManager.devices
    val connectionEvents: StateFlow<List<ConnectionEvent>> = connectionStore.events

    private val _toolMessage = MutableStateFlow<String?>(null)
    /** One-shot messages from the tools (tracker sound, device manager); the UI shows and clears them. */
    val toolMessage: StateFlow<String?> = _toolMessage
    fun consumeToolMessage() { _toolMessage.value = null }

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

    // Device manager
    fun openDeviceManager() = pairedManager.open()
    fun refreshPaired() = pairedManager.refresh()
    fun setAudioConnected(address: String, connect: Boolean) {
        val ok = pairedManager.setAudioConnected(address, connect)
        _toolMessage.value = when {
            !ok -> "This phone doesn't let apps ${if (connect) "connect" else "disconnect"} audio directly. Use Bluetooth settings."
            connect -> "Connecting…"
            else -> "Disconnecting…"
        }
        viewModelScope.launch {
            kotlinx.coroutines.delay(2_500)
            pairedManager.refresh()
        }
    }
    fun unpair(address: String) {
        _toolMessage.value = if (pairedManager.unpair(address)) "Pairing removed." else "This phone doesn't let apps remove pairings. Use Bluetooth settings."
    }
    fun setAudioRule(address: String, rule: AudioRule?) = settings.setAudioRule(address, rule)

    /** The current media volume as a percentage, for "remember this volume". */
    fun currentMediaVolumePercent(): Int {
        val audio = app.getSystemService(android.media.AudioManager::class.java) ?: return 50
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100 / max
    }

    // Connection history
    fun clearConnectionHistory() = connectionStore.clear()

    // Adapter info
    fun adapterFacts(): List<AdapterFact> = AdapterInfo.read(app)

    // Tracker sound
    fun playTrackerSound(address: String) {
        if (ringing) return
        _toolMessage.value = "Connecting to the tracker…"
        val type = uiState.value.devices.firstOrNull { it.address == address }?.trackerType
            ?: settings.favorite(address)?.trackerType?.let { n -> TrackerType.entries.firstOrNull { it.name == n } }
            ?: TrackerType.UNKNOWN_TRACKER
        ringing = true
        viewModelScope.launch {
            try {
                _toolMessage.value = trackerSound.playSound(address, type)
            } finally {
                ringing = false
            }
        }
    }

    // My trackers
    fun claimTracker(address: String, nickname: String, type: TrackerType) {
        ScanManager.claimTracker(address, nickname, type)
        _toolMessage.value = "Saved as \"${nickname.trim().ifEmpty { type.label }}\". Find it under My trackers."
    }

    fun unclaimTracker(address: String) = ScanManager.unclaimTracker(address)

    /** Opens the Tile app, which can ring your own Tile. Returns false when it isn't installed. */
    fun openTileApp(): Boolean {
        val intent = app.packageManager.getLaunchIntentForPackage(TILE_APP_PACKAGE) ?: return false
        return runCatching {
            app.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun hasTileApp(): Boolean = app.packageManager.getLaunchIntentForPackage(TILE_APP_PACKAGE) != null

    // Direct-connection signal for the finder
    fun isConnectedToPhone(address: String): Boolean = linkMonitor.isConnectedToPhone(address)
    fun startLink(address: String) = linkMonitor.start(address)
    fun stopLink() = linkMonitor.stop()

    // Updates (GitHub build, opt-in)
    fun setUpdatesEnabled(enabled: Boolean) {
        settings.setUpdatesEnabled(enabled)
        if (enabled) checkForUpdates() else updater?.reset()
    }

    fun checkForUpdates(announce: Boolean = false) {
        val u = updater ?: return
        if (!settings.updatesEnabled.value) return
        viewModelScope.launch {
            u.check()
            settings.lastUpdateCheckMs = System.currentTimeMillis()
            val s = u.state.value
            if (announce && s is UpdateState.Available) {
                _toolMessage.value = "Blue Pulse ${s.release.version} is available. Open Settings › Updates to install it."
            }
        }
    }

    fun downloadUpdate() {
        val u = updater ?: return
        viewModelScope.launch { u.download() }
    }

    fun installUpdate() = updater?.install()

    // Terminal macros
    fun setMacro(index: Int, macro: Macro?) = settings.setMacro(index, macro)

    // Settings
    fun setThemeMode(mode: ThemeMode) = settings.setThemeMode(mode)
    fun setDynamicColor(enabled: Boolean) = settings.setDynamicColor(enabled)
    fun setAlertFavorites(enabled: Boolean) = settings.setAlertFavorites(enabled)
    fun setAlertNewDevices(enabled: Boolean) = settings.setAlertNewDevices(enabled)
    fun setAlertLeftBehind(enabled: Boolean) = settings.setAlertLeftBehind(enabled)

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

    init {
        // At most one automatic check a day, and only if the user opted in.
        if (updater != null && settings.updatesEnabled.value &&
            System.currentTimeMillis() - settings.lastUpdateCheckMs > 24 * 60 * 60_000L
        ) {
            checkForUpdates(announce = true)
        }
    }

    override fun onCleared() {
        linkMonitor.stop()
        gatt.disconnect()
        classicSerial.disconnect()
        hid.stop()
        pairedManager.close()
        beacon.stopAdvertising()
        audio.stopTone()
        super.onCleared()
    }
}

private const val TILE_APP_PACKAGE = "com.thetileapp.tile"
