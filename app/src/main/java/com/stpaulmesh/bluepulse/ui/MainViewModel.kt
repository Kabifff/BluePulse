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
import android.net.Uri
import android.util.Log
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
import com.stpaulmesh.bluepulse.data.AutoConnector
import com.stpaulmesh.bluepulse.data.BackupException
import com.stpaulmesh.bluepulse.data.BackupManager
import com.stpaulmesh.bluepulse.data.ReadBackup
import com.stpaulmesh.bluepulse.data.ScanLog
import com.stpaulmesh.bluepulse.domain.ScanLogDevice
import com.stpaulmesh.bluepulse.domain.ScanLogEntry
import com.stpaulmesh.bluepulse.data.EarbudsMonitor
import com.stpaulmesh.bluepulse.domain.BatteryReading
import com.stpaulmesh.bluepulse.domain.BatteryStats
import com.stpaulmesh.bluepulse.domain.BatterySummary
import com.stpaulmesh.bluepulse.domain.EarbudsReading
import com.stpaulmesh.bluepulse.data.Favorite
import com.stpaulmesh.bluepulse.data.GattInspectorRepository
import com.stpaulmesh.bluepulse.data.MeshtasticClient
import com.stpaulmesh.bluepulse.data.KeyFinders
import com.stpaulmesh.bluepulse.data.LinkRssiMonitor
import com.stpaulmesh.bluepulse.data.LinkState
import com.stpaulmesh.bluepulse.data.LocationHelper
import com.stpaulmesh.bluepulse.data.Macro
import com.stpaulmesh.bluepulse.data.NfcStatus
import com.stpaulmesh.bluepulse.data.NfcTagReader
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
import com.stpaulmesh.bluepulse.data.FixTest
import com.stpaulmesh.bluepulse.domain.FixComparison
import com.stpaulmesh.bluepulse.domain.FixProbe
import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.domain.wifiFacts
import com.stpaulmesh.bluepulse.domain.InterferenceSourceAnalyzer
import com.stpaulmesh.bluepulse.domain.MeshException
import com.stpaulmesh.bluepulse.domain.NoiseHour
import com.stpaulmesh.bluepulse.domain.InterferenceReport
import com.stpaulmesh.bluepulse.domain.MakerApp
import com.stpaulmesh.bluepulse.domain.MakerApps
import com.stpaulmesh.bluepulse.domain.SafePlace
import com.stpaulmesh.bluepulse.domain.SourcesReport
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.export.ScanDataCsvExporter
import com.stpaulmesh.bluepulse.hid.HidDeviceController
import com.stpaulmesh.bluepulse.hid.KeyboardLayout
import com.stpaulmesh.bluepulse.service.BleBackgroundService
import com.stpaulmesh.bluepulse.tile.TileAccess
import com.stpaulmesh.bluepulse.tile.TileAccessProvider
import com.stpaulmesh.bluepulse.tile.TileAccountState
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import com.stpaulmesh.bluepulse.update.AppUpdater
import com.stpaulmesh.bluepulse.update.UpdateInterval
import com.stpaulmesh.bluepulse.update.UpdateMode
import com.stpaulmesh.bluepulse.update.UpdateSchedule
import com.stpaulmesh.bluepulse.update.UpdateState
import com.stpaulmesh.bluepulse.update.UpdaterProvider
import kotlinx.coroutines.Dispatchers
import android.os.Build
import com.stpaulmesh.bluepulse.BuildConfig
import com.stpaulmesh.bluepulse.export.ReportChoice
import com.stpaulmesh.bluepulse.export.ReportPdf
import com.stpaulmesh.bluepulse.export.TrackerReport
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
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

/** A before/after measurement in progress. Not [counting] while settling in, or while the scan is held up. */
data class FixRun(val isAfter: Boolean, val seconds: Double = 0.0, val counting: Boolean = false)

private const val REPORT_NAME = "BluePulse-tracker-report"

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
    private val batteryStore = (app as BluePulseApp).batteryHistory
    @Volatile private var ringing = false

    /** Null in the store build (F-Droid / Google Play), which the store keeps up to date. */
    val updater: AppUpdater? = UpdaterProvider.create(app)
    val updateState: StateFlow<UpdateState> = updater?.state ?: MutableStateFlow(UpdateState.Idle)
    val updatesEnabled: StateFlow<Boolean> = settings.updatesEnabled
    val updateMode: StateFlow<UpdateMode> = settings.updateMode
    val updateCheckOnStartup: StateFlow<Boolean> = settings.updateCheckOnStartup
    val updateInterval: StateFlow<UpdateInterval> = settings.updateInterval

    val themeMode: StateFlow<ThemeMode> = settings.themeMode
    val finderHelpSeen: StateFlow<Boolean> = settings.finderHelpSeen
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
    private val foundTagStore = (app as BluePulseApp).foundTags
    val foundTags: StateFlow<List<FoundTag>> = foundTagStore.tags
    val safePlaces: StateFlow<List<SafePlace>> = settings.safePlaces
    val keyFindersConnected: StateFlow<Set<String>> = KeyFinders.connected

    /** Null in the store build. In the GitHub build: ring your own Tiles after one Tile sign-in. */
    val tileAccess: TileAccess? = TileAccessProvider.create(app)
    val tileAccount: StateFlow<TileAccountState> = tileAccess?.state ?: MutableStateFlow(TileAccountState())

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

    // Before/after test: did a fix help?
    private val fixStore = (app as BluePulseApp).fixTest
    val fixTest: StateFlow<FixTest> = fixStore.test
    private val _fixRun = MutableStateFlow<FixRun?>(null)
    /** The measurement going on now, if any. */
    val fixRun: StateFlow<FixRun?> = _fixRun
    private var fixJob: Job? = null

    /** Measures for a minute. The first time is "before"; with one saved, it's "after". */
    fun measureFix() {
        if (fixJob?.isActive == true) return
        val isAfter = fixTest.value.before != null
        val probe = FixProbe(System.currentTimeMillis())
        _fixRun.value = FixRun(isAfter)
        fixJob = viewModelScope.launch {
            try {
                ScanManager.fixProbe = probe
                while (!probe.done) {
                    delay(250)
                    _fixRun.value = FixRun(isAfter, probe.measuredSeconds, probe.counting)
                }
                // Read last, so a router's new channel has had time to turn up in the Wi-Fi scan.
                val reading = probe.reading(System.currentTimeMillis(), interference.value?.let(::wifiFacts).orEmpty()) ?: return@launch
                if (!isAfter && !FixComparison.usable(reading)) {
                    _toolMessage.value = "Too few Bluetooth devices were heard to compare. Try again where there are more around."
                } else {
                    fixStore.save(if (isAfter) fixTest.value.copy(after = reading) else FixTest(before = reading))
                }
            } finally {
                if (ScanManager.fixProbe === probe) {
                    ScanManager.fixProbe = null
                    _fixRun.value = null
                }
            }
        }
    }

    fun cancelFixRun() { fixJob?.cancel() }

    /** The last result becomes the "before" for trying something else. */
    fun nextFix() { fixTest.value.after?.let { fixStore.save(FixTest(before = it)) } }

    fun clearFixTest() = fixStore.save(FixTest())

    /** Wi-Fi scanning runs only while a screen that needs it is open. */
    fun acquireWifi(fast: Boolean) = WifiScanner.acquire(fast)
    fun releaseWifi(fast: Boolean) = WifiScanner.release(fast)
    fun refreshWifi() = WifiScanner.refresh()
    fun routerUrl(): String? = WifiScanner.routerAddress()?.let { "http://$it" }
    fun receptionHistory() = ScanManager.receptionHistory()
    val noiseHours: StateFlow<List<NoiseHour>> = ScanManager.noiseHistory.hours
    fun clearNoiseHistory() = ScanManager.noiseHistory.clear()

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
        val type = settings.favorite(address)?.trackerType?.let { n -> TrackerType.entries.firstOrNull { it.name == n } }
            ?: uiState.value.devices.firstOrNull { it.address == address }?.trackerType
            ?: TrackerType.UNKNOWN_TRACKER
        ringing = true
        viewModelScope.launch {
            try {
                _toolMessage.value = when {
                    type == TrackerType.KEY_FINDER -> KeyFinders.ring(address)
                    // Your own Tile, with its key from the Tile account: ring it properly. Someone
                    // else's Tile gets the standard "play sound" command below.
                    type == TrackerType.TILE && tileAccount.value.signedIn && settings.favorite(address)?.owned == true ->
                        tileAccess?.ring(address) ?: trackerSound.playSound(address, type)
                    else -> trackerSound.playSound(address, type)
                }
            } finally {
                ringing = false
            }
        }
    }

    // Tile account (GitHub build)
    fun signInToTile(email: String, password: String) {
        val access = tileAccess ?: return
        viewModelScope.launch {
            if (access.signIn(email, password)) {
                val n = access.state.value.tiles.size
                _toolMessage.value = "Signed in. Saved the keys for $n Tile${if (n == 1) "" else "s"}; your password wasn't kept."
            }
        }
    }

    fun signOutOfTile() {
        tileAccess?.signOut()
        _toolMessage.value = "Signed out. The Tile keys are deleted from this phone."
    }

    // Key finders: stay connected so they beep when you walk away and their button rings the phone
    fun setKeyFinderWatch(address: String, enabled: Boolean) {
        KeyFinders.setWatch(address, enabled)
        if (enabled && !uiState.value.isScanning) {
            _toolMessage.value = "It connects when you start scanning, and stays connected while the scan runs."
        }
    }

    // Tracker makers' apps
    /** The maker apps for [type] that are installed on this phone. */
    fun installedMakerApps(type: TrackerType): List<MakerApp> =
        MakerApps.forType(type).filter { app.packageManager.getLaunchIntentForPackage(it.packageName) != null }

    fun openMakerApp(maker: MakerApp): Boolean = openApp(maker.packageName)

    private fun openApp(packageName: String): Boolean {
        val intent = app.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return runCatching { app.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    // Safe places for the left-behind warning
    fun addSafePlaceHere(name: String, radiusM: Int) {
        val here = LocationHelper.lastKnown(app)
        if (here == null) {
            _toolMessage.value = "Couldn't get this phone's location. Allow Location for Blue Pulse, turn Location on, and try again."
            return
        }
        val label = name.trim().ifEmpty { "Safe place ${safePlaces.value.size + 1}" }
        settings.addSafePlace(SafePlace(label.take(30), here.lat, here.lon, radiusM))
        _toolMessage.value = "Saved \"$label\". No left-behind warnings within $radiusM m of here."
    }

    fun removeSafePlace(place: SafePlace) = settings.removeSafePlace(place)

    // Found trackers, read by NFC tap
    fun nfcStatus(): NfcStatus = NfcTagReader.status(app)

    /** Called on a binder thread by NFC reader mode. */
    fun onNfcTag(tag: android.nfc.Tag) {
        viewModelScope.launch(Dispatchers.IO) {
            val url = runCatching { NfcTagReader.readLink(tag) }.getOrNull()
            if (url == null) {
                _toolMessage.value = "That tag doesn't hold a web link. Hold the phone on the tracker's NFC spot (the white side of an AirTag) and keep still."
                return@launch
            }
            val where = LocationHelper.lastKnown(app)
            val added = foundTagStore.add(FoundTag(url, System.currentTimeMillis(), where?.lat, where?.lon))
            _toolMessage.value = if (added) "Tracker saved. Tap \"Open page\" to see its serial number." else "Already saved."
        }
    }

    fun setFoundTagNote(timeMs: Long, note: String) = foundTagStore.setNote(timeMs, note)
    fun removeFoundTag(timeMs: Long) = foundTagStore.remove(timeMs)

    // Tracker report
    suspend fun trackerReport(choice: ReportChoice, history: List<TrackerHistoryEntry>): ReportPdf = withContext(Dispatchers.Default) {
        val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val phone = if (Build.MODEL.startsWith(maker, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
        val blocks = TrackerReport(
            settings.safePlaces.value, "Blue Pulse ${BuildConfig.VERSION_NAME}, $phone, Android ${Build.VERSION.RELEASE}"
        ).build(choice, history, foundTagStore.tags.value)
        ReportPdf.of(blocks, footer = "Bluetooth tracker report, made with Blue Pulse")
    }

    fun saveTrackerReport(uri: Uri, choice: ReportChoice, history: List<TrackerHistoryEntry>) {
        viewModelScope.launch(Dispatchers.IO) {
            _toolMessage.value = try {
                val report = trackerReport(choice, history)
                checkNotNull(app.contentResolver.openOutputStream(uri, "wt")).use(report::writeTo)
                "Report saved."
            } catch (e: Exception) {
                Log.w("MainViewModel", "Couldn't write the report", e)
                "Couldn't write the report, so that file isn't usable. Try again, or pick another place."
            }
        }
    }

    /** Writes the report where the share sheet can hand it on. The one shared before it is deleted. */
    suspend fun trackerReportFile(choice: ReportChoice, history: List<TrackerHistoryEntry>): File? = withContext(Dispatchers.IO) {
        try {
            val dir = File(app.cacheDir, "shared").apply { mkdirs() }
            dir.listFiles { f -> f.name.startsWith(REPORT_NAME) }?.forEach { it.delete() }
            val report = trackerReport(choice, history)
            File(dir, "$REPORT_NAME-${java.time.LocalDate.now()}.pdf").also { f -> f.outputStream().use(report::writeTo) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w("MainViewModel", "Couldn't write the report", e)
            null
        }
    }

    // Screens opened from outside (a notification)
    private val _openScreen = MutableStateFlow<String?>(null)
    val openScreenRequest: StateFlow<String?> = _openScreen
    fun openScreen(screen: String) { _openScreen.value = screen }
    fun consumeOpenScreen() { _openScreen.value = null }

    // Scan log
    val scanLogEnabled: StateFlow<Boolean> = settings.scanLogEnabled.state
    val scanLogDays: StateFlow<Int> = settings.scanLogDays.state
    fun setScanLogEnabled(on: Boolean) {
        settings.scanLogEnabled.set(on)
        if (!on) viewModelScope.launch(Dispatchers.IO) { ScanLog.flush() }
    }
    fun setScanLogDays(days: Int) {
        settings.scanLogDays.set(days)
        viewModelScope.launch(Dispatchers.IO) { ScanLog.prune(); loadScanLog() }
    }
    private val _scanLogDevices = MutableStateFlow<List<ScanLogDevice>>(emptyList())
    val scanLogDevices: StateFlow<List<ScanLogDevice>> = _scanLogDevices
    private val _scanLogBytes = MutableStateFlow(0L)
    val scanLogBytes: StateFlow<Long> = _scanLogBytes
    private val _scanLogLoading = MutableStateFlow(false)
    val scanLogLoading: StateFlow<Boolean> = _scanLogLoading
    fun refreshScanLog() { viewModelScope.launch(Dispatchers.IO) { loadScanLog() } }
    private fun loadScanLog() {
        _scanLogLoading.value = true
        try {
            ScanLog.flush()
            _scanLogDevices.value = ScanLog.devices()
            _scanLogBytes.value = ScanLog.sizeBytes()
        } finally {
            _scanLogLoading.value = false
        }
    }
    suspend fun scanLogEntries(address: String): List<ScanLogEntry> =
        kotlinx.coroutines.withContext(Dispatchers.IO) { ScanLog.entries(address).toList() }
    suspend fun exportScanLog(address: String?): File? =
        kotlinx.coroutines.withContext(Dispatchers.IO) { ScanLog.export(app.cacheDir, address) }
    fun clearScanLog() { viewModelScope.launch(Dispatchers.IO) { ScanLog.clear(); loadScanLog() } }

    // Bluetooth remote
    val hidLayout: StateFlow<KeyboardLayout> = settings.hidLayout.state
        .map { KeyboardLayout.fromName(it.firstOrNull()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, KeyboardLayout.fromName(settings.hidLayout.value.firstOrNull()))
    fun setHidLayout(l: KeyboardLayout) = settings.hidLayout.set(listOf(l.name))

    // Auto-connect
    val autoConnectOrder: StateFlow<List<String>> = settings.autoConnectOrder.state
    val autoConnectWaitSec: StateFlow<Int> = settings.autoConnectWaitSec.state
    val autoConnectRounds: StateFlow<Int> = settings.autoConnectRounds.state
    val autoConnectPreferHigher: StateFlow<Boolean> = settings.autoConnectPreferHigher.state
    val autoConnectOnBluetoothOn: StateFlow<Boolean> = settings.autoConnectOnBluetoothOn.state
    val autoConnectStatus: StateFlow<String?> = AutoConnector.status
    val autoConnectRunning: StateFlow<Boolean> = AutoConnector.running
    fun setAutoConnectOrder(order: List<String>) = settings.autoConnectOrder.set(order)
    fun setAutoConnectWaitSec(s: Int) = settings.autoConnectWaitSec.set(s.coerceIn(3, 60))
    fun setAutoConnectRounds(n: Int) = settings.autoConnectRounds.set(n.coerceIn(1, 5))
    fun setAutoConnectPreferHigher(on: Boolean) = settings.autoConnectPreferHigher.set(on)
    fun setAutoConnectOnBluetoothOn(on: Boolean) = settings.autoConnectOnBluetoothOn.set(on)
    fun runAutoConnect() = AutoConnector.run(app, settings)
    fun cancelAutoConnect() = AutoConnector.cancel()

    // Battery history
    val batterySummaries: StateFlow<List<BatterySummary>> = batteryStore.readings
        .map { all -> all.groupBy { it.key }.values.mapNotNull { BatteryStats.summarize(it) }.sortedByDescending { it.latest.timeMs } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val batteryReadings: StateFlow<List<BatteryReading>> = batteryStore.readings
    val lowBatteryAlert: StateFlow<Boolean> = settings.lowBatteryAlert.state
    val lowBatteryPercent: StateFlow<Int> = settings.lowBatteryPercent.state
    fun setLowBatteryAlert(on: Boolean) = settings.lowBatteryAlert.set(on)
    fun setLowBatteryPercent(p: Int) = settings.lowBatteryPercent.set(p.coerceIn(5, 50))
    fun forgetBattery(key: String) = batteryStore.forget(key)
    fun clearBatteryHistory() = batteryStore.clear()
    /** Reads the batteries of connected paired devices now. */
    fun refreshBatteries() { pairedManager.open(); pairedManager.refresh() }

    // Earbuds (AirPods / Beats)
    val earbuds: StateFlow<EarbudsReading?> = EarbudsMonitor.reading
    val earbudsConnected: StateFlow<String?> = EarbudsMonitor.connectedName
    val earbudsPopup: StateFlow<Boolean> = settings.earbudsPopup.state
    val earDetection: StateFlow<Boolean> = settings.earDetection.state
    fun setEarbudsPopup(on: Boolean) {
        settings.earbudsPopup.set(on)
        EarbudsMonitor.updateBackgroundScan()
    }
    fun setEarDetection(on: Boolean) {
        settings.earDetection.set(on)
        EarbudsMonitor.updateBackgroundScan()
    }
    /** Looks for earbuds now, even if none are connected (to check their batteries in the case). */
    fun startEarbudsScan() = EarbudsMonitor.setLooking(true)
    fun stopEarbudsScan() = EarbudsMonitor.setLooking(false)

    // My trackers
    fun claimTracker(address: String, nickname: String, type: TrackerType) {
        ScanManager.claimTracker(address, nickname, type)
        _toolMessage.value = "Saved as \"${nickname.trim().ifEmpty { type.label }}\". Find it under My trackers."
    }

    fun unclaimTracker(address: String) = ScanManager.unclaimTracker(address)

    /** Opens the Tile app, which can ring your own Tile. Returns false when it isn't installed. */
    fun openTileApp(): Boolean = openApp(MakerApps.TILE)

    fun hasTileApp(): Boolean = app.packageManager.getLaunchIntentForPackage(MakerApps.TILE) != null

    // Direct-connection signal for the finder
    fun isConnectedToPhone(address: String): Boolean = linkMonitor.isConnectedToPhone(address)
    fun startLink(address: String) = linkMonitor.start(address)
    fun stopLink() = linkMonitor.stop()

    // Updates (GitHub build: manual check on demand, opt-in auto-check / auto-install with schedule)
    fun setUpdatesEnabled(enabled: Boolean) {
        settings.setUpdatesEnabled(enabled)
        if (enabled) maybeRunScheduledUpdateCheck(isStartup = true) else updater?.reset()
    }

    fun setUpdateMode(mode: UpdateMode) {
        settings.setUpdateMode(mode)
        when (mode) {
            UpdateMode.MANUAL -> {
                if (updater?.state?.value is UpdateState.UpToDate) updater.reset()
            }
            UpdateMode.AUTO_CHECK -> {
                if (updater?.state?.value is UpdateState.Idle && settings.updateCheckOnStartup.value) {
                    maybeRunScheduledUpdateCheck(isStartup = true)
                }
            }
            UpdateMode.AUTO_INSTALL -> {
                val u = updater ?: return
                val cur = u.state.value
                if (cur is UpdateState.Available) {
                    viewModelScope.launch {
                        u.download()
                        if (u.state.value is UpdateState.ReadyToInstall) u.install()
                    }
                } else if (cur is UpdateState.ReadyToInstall) {
                    installUpdate()
                } else if (settings.updateCheckOnStartup.value) {
                    maybeRunScheduledUpdateCheck(isStartup = true)
                }
            }
        }
    }

    fun setUpdateCheckOnStartup(enabled: Boolean) = settings.setUpdateCheckOnStartup(enabled)

    fun setUpdateInterval(interval: UpdateInterval) = settings.setUpdateInterval(interval)

    private fun maybeRunScheduledUpdateCheck(isStartup: Boolean) {
        if (updater == null) return
        val due = UpdateSchedule.shouldRunScheduledCheck(
            mode = settings.updateMode.value,
            checkOnStartup = settings.updateCheckOnStartup.value,
            interval = settings.updateInterval.value,
            lastCheckMs = settings.lastUpdateCheckMs,
            nowMs = System.currentTimeMillis(),
            isStartup = isStartup
        )
        if (due) checkForUpdates(announce = true, interactive = false)
    }

    fun checkForUpdates(announce: Boolean = false, interactive: Boolean = true) {
        val u = updater ?: return
        if (!interactive && settings.updateMode.value == UpdateMode.MANUAL) return
        viewModelScope.launch {
            u.check()
            settings.lastUpdateCheckMs = System.currentTimeMillis()
            val s = u.state.value
            if (s is UpdateState.Available) {
                if (!interactive && settings.updateMode.value == UpdateMode.AUTO_INSTALL) {
                    _toolMessage.value = "Blue Pulse ${s.release.version} found — downloading update automatically…"
                    u.download()
                    if (u.state.value is UpdateState.ReadyToInstall) {
                        u.install()
                    }
                } else if (announce) {
                    _toolMessage.value = "Blue Pulse ${s.release.version} is available. Open Settings › Updates to install it."
                }
            }
        }
    }

    fun downloadUpdate() {
        val u = updater ?: return
        viewModelScope.launch { u.download() }
    }

    fun installUpdate() {
        val u = updater ?: return
        viewModelScope.launch { u.install() }
    }

    // Terminal macros
    fun setMacro(index: Int, macro: Macro?) = settings.setMacro(index, macro)

    // Settings
    fun setThemeMode(mode: ThemeMode) = settings.setThemeMode(mode)
    fun setFinderHelpSeen() = settings.setFinderHelpSeen()
    fun setDynamicColor(enabled: Boolean) = settings.setDynamicColor(enabled)
    fun setAlertFavorites(enabled: Boolean) = settings.setAlertFavorites(enabled)
    fun setAlertNewDevices(enabled: Boolean) = settings.setAlertNewDevices(enabled)
    fun setAlertLeftBehind(enabled: Boolean) = settings.setAlertLeftBehind(enabled)

    // Backup file
    private val backups = BackupManager(settings, ScanManager.trackerHistory, foundTagStore)
    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy
    private val _pendingRestore = MutableStateFlow<ReadBackup?>(null)
    /** A backup that was read and checked. Nothing changes until [confirmRestore]. */
    val pendingRestore: StateFlow<ReadBackup?> = _pendingRestore

    fun saveBackup(uri: Uri) = backupWork {
        _toolMessage.value = try {
            backups.write(app.contentResolver, uri)
            "Backup saved."
        } catch (e: Exception) {
            Log.w("MainViewModel", "Couldn't write the backup", e)
            "Couldn't write the backup, so that file isn't usable. Try again, or pick another place."
        }
    }

    fun openBackup(uri: Uri) = backupWork {
        try {
            _pendingRestore.value = backups.read(app.contentResolver, uri)
        } catch (e: BackupException) {
            _toolMessage.value = e.message
        }
    }

    fun cancelRestore() { _pendingRestore.value = null }

    fun confirmRestore() {
        val backup = _pendingRestore.value ?: return
        _pendingRestore.value = null
        backupWork {
            val saved = backups.restore(backup.data)
            ScanManager.onSettingsRestored()
            EarbudsMonitor.updateBackgroundScan()
            _toolMessage.value = if (saved) "Backup restored."
            else "This phone couldn't save everything from the backup. Free up some storage and restore it again."
        }
    }

    private fun backupWork(work: () -> Unit) {
        if (!_backupBusy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try { work() } finally { _backupBusy.value = false }
        }
    }

    // Meshtastic node list
    private val meshClient = MeshtasticClient(app)
    private val _mesh = MutableStateFlow<MeshState?>(null)
    val mesh: StateFlow<MeshState?> = _mesh
    private var meshJob: Job? = null

    /** Connects, reads the node's list and disconnects. The list it read before stays up meanwhile. */
    fun readMeshNodes(address: String) {
        val before = _mesh.value?.takeIf { it.address == address }
        if (before?.reading == true) return
        val last = meshJob
        last?.cancel()
        _mesh.value = MeshState(address, reading = true, list = before?.list)
        meshJob = viewModelScope.launch {
            last?.join() // let the last connection close first
            val result = runCatching {
                meshClient.readNodes(address) { n -> _mesh.update { it?.copy(count = n) } }
            }
            ensureActive() // left the screen
            result.onSuccess { _mesh.value = MeshState(address, list = it) }
                .onFailure { e ->
                    val why = (e as? MeshException)?.message ?: "Couldn't read the node. Try again."
                    _mesh.update { it?.copy(reading = false, error = why) }
                }
        }
    }

    fun stopMeshRead() {
        meshJob?.cancel()
        _mesh.update { it?.copy(reading = false, count = 0, error = null) }
    }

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
        // Every battery level the device manager reads goes into the battery history.
        viewModelScope.launch {
            pairedManager.devices.collect { list ->
                list.filter { it.connected }.forEach { batteryStore.recordDevice(it.address, it.name, it.batteryPercent) }
            }
        }
        // Opt-in automatic update check on startup and on the user's chosen periodic schedule (6h / 12h / 24h / weekly).
        if (updater != null) {
            maybeRunScheduledUpdateCheck(isStartup = true)
            viewModelScope.launch {
                while (true) {
                    delay(15 * 60_000L)
                    maybeRunScheduledUpdateCheck(isStartup = false)
                }
            }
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

