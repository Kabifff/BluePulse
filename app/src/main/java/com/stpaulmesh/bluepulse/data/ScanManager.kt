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
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.stpaulmesh.bluepulse.decoder.AdvertisingPacketDecoder
import com.stpaulmesh.bluepulse.decoder.BeaconParser
import com.stpaulmesh.bluepulse.decoder.Meshtastic
import com.stpaulmesh.bluepulse.decoder.SensorParser
import com.stpaulmesh.bluepulse.decoder.SensorReading
import com.stpaulmesh.bluepulse.decoder.toHex
import com.stpaulmesh.bluepulse.domain.AdvancedInterferenceAnalyzer
import com.stpaulmesh.bluepulse.domain.AssignedNumbers
import com.stpaulmesh.bluepulse.domain.BurstDetector
import com.stpaulmesh.bluepulse.domain.DropCounter
import com.stpaulmesh.bluepulse.domain.FindMyBattery
import com.stpaulmesh.bluepulse.domain.FixProbe
import com.stpaulmesh.bluepulse.domain.ReceptionMeter
import com.stpaulmesh.bluepulse.domain.ReceptionSecond
import com.stpaulmesh.bluepulse.domain.RssiSample
import com.stpaulmesh.bluepulse.domain.SafePlaces
import com.stpaulmesh.bluepulse.domain.AppleEarbuds
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.domain.TrackerDetectorEngine
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.domain.estimateAdvertisingIntervalMs
import com.stpaulmesh.bluepulse.service.AlertNotifier
import com.stpaulmesh.bluepulse.service.BleBackgroundService
import com.stpaulmesh.bluepulse.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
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
    private const val FORGET_CLASSIC_AFTER_MS = 5 * 60_000L
    private const val HISTORY_MS = 2 * 60_000L
    private const val DROPS_EVERY_MS = 10_000L
    private const val WIDGET_MIN_INTERVAL_MS = 15_000L
    private const val FAVORITE_ABSENT_MS = 2 * 60_000L
    private const val LEFT_BEHIND_MS = 2 * 60_000L
    private const val TRACKER_HISTORY_EVERY_MS = 30_000L
    private const val MAX_SESSION_SEEN = 20_000

    private lateinit var appContext: Context
    private lateinit var settings: SettingsStore
    lateinit var trackerHistory: TrackerHistoryStore
        private set
    /** How busy each hour was. */
    lateinit var noiseHistory: NoiseHistoryStore
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val records = ConcurrentHashMap<String, DeviceRecord>()
    private val rssiHistory = ConcurrentHashMap<String, ArrayDeque<RssiPoint>>()
    private val advTimes = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val analyzer = AdvancedInterferenceAnalyzer()
    private val trackerEngine = TrackerDetectorEngine()
    private val decoder = AdvertisingPacketDecoder()
    private val followerAlerts = ConcurrentHashMap<String, TrackerAlert>()
    private val notifiedFollowers = ConcurrentHashMap.newKeySet<String>()
    private val trackerHistoryLastWrite = HashMap<String, Long>()
    private val favoriteLastWrite = HashMap<String, Long>()
    /** Phones and tags change address every few minutes, so a scan left running meets new ones forever. */
    private val sessionSeen = LinkedHashSet<String>()
    private var sessionSeenTotal = 0
    /** Favorites heard during this scan session, and when — for the "left behind" alert. */
    private val favoritePresence = ConcurrentHashMap<String, Long>()
    private val leftBehindNotified = ConcurrentHashMap.newKeySet<String>()
    /** Packets heard per second, for spotting interference that no scan can name. */
    private val reception = ReceptionMeter()
    /** Set while the before/after test is measuring. */
    @Volatile var fixProbe: FixProbe? = null
    private val dropCounter = DropCounter()
    private var dropsCheckedMs = 0L
    private var scanStartedMs = 0L
    private var lastAsleepMs = 0L

    private var scanJob: Job? = null
    private var tickerJob: Job? = null
    private var lastWidgetPush = 0L
    private var lastWidgetKey = ""
    private var classicReceiver: BroadcastReceiver? = null

    private val _state = MutableStateFlow(ScanState())
    val state: StateFlow<ScanState> = _state

    /** Every RSSI reading as it arrives — used by the finder for smooth, fast updates. */
    private val _samples = MutableSharedFlow<RssiPoint>(extraBufferCapacity = 256)
    val samples: SharedFlow<RssiPoint> = _samples

    fun init(context: Context, settingsStore: SettingsStore) {
        appContext = context.applicationContext
        settings = settingsStore
        trackerHistory = TrackerHistoryStore(appContext)
        noiseHistory = NoiseHistoryStore(appContext)
        AssignedNumbers.load(appContext)
    }

    val bluetoothAdapter: BluetoothAdapter?
        get() = appContext.getSystemService(BluetoothManager::class.java)?.adapter

    @Synchronized
    fun start() {
        if (scanJob?.isActive == true) return
        tickerJob?.cancel()
        favoritePresence.clear()
        leftBehindNotified.clear()
        reception.restart()
        scanStartedMs = System.currentTimeMillis()
        _state.update { it.copy(isScanning = true, error = null) }
        KeyFinders.startWatching()
        scanJob = scope.launch {
            val job = coroutineContext[Job]
            BleScannerRepository(bluetoothAdapter).startScan()
                .catch { e -> _state.update { it.copy(error = e.message ?: "Scan stopped unexpectedly.") } }
                .collect { onResult(it) }
            scanEnded(job)
        }
        tickerJob = scope.launch {
            while (isActive) {
                publish()
                delay(1_000)
            }
        }
    }

    /**
     * The scan ended by itself, for example because Bluetooth was turned off. Stops everything that goes
     * with it, the service and its "scanning" notification included. The error stays on screen.
     */
    @Synchronized
    private fun scanEnded(job: Job?) {
        if (scanJob !== job) return // already stopped, or started again
        stop()
        appContext.stopService(Intent(appContext, BleBackgroundService::class.java))
    }

    @Synchronized
    fun stop() {
        scanJob?.cancel()
        tickerJob?.cancel()
        scanJob = null
        tickerJob = null
        _state.update { it.copy(isScanning = false) }
        KeyFinders.stopWatching()
        trackerHistory.save()
        noiseHistory.flush()
        scope.launch { ScanLog.flush() }
        scope.launch { WidgetUpdater.push(appContext, "IDLE", 0, force = true) }
    }

    fun clear() {
        records.clear()
        rssiHistory.clear()
        advTimes.clear()
        reception.reset()
        followerAlerts.clear()
        trackerEngine.reset()
        publish()
    }

    fun setTrusted(address: String, trusted: Boolean) {
        settings.setTrusted(address, trusted)
        records.computeIfPresent(address) { _, r -> r.copy(isTrusted = trusted) }
        publish()
    }

    fun setFavorite(address: String, favorite: Boolean) {
        settings.setFavorite(address, favorite)
        if (favorite) settings.markFavoriteSeen(address, records[address]?.lastSeenMs ?: 0L, null, null)
        refreshFavorite(address)
    }

    fun rename(address: String, nickname: String?) {
        settings.rename(address, nickname)
        refreshFavorite(address)
    }

    /**
     * Saves a tracker as the user's own: a named favorite that's trusted, kept out of the
     * "following you" alerts, and listed under "My trackers".
     */
    fun claimTracker(address: String, nickname: String, type: TrackerType) {
        settings.claimTracker(address, nickname, type.name)
        settings.markFavoriteSeen(address, records[address]?.lastSeenMs ?: 0L, null, null)
        settings.setTrusted(address, true)
        followerAlerts.remove(address)
        notifiedFollowers.remove(address)
        records.computeIfPresent(address) { _, r -> r.copy(isTrusted = true, possibleFollower = false) }
        refreshFavorite(address)
    }

    fun unclaimTracker(address: String) {
        KeyFinders.forget(address)
        settings.unclaimTracker(address)
        setTrusted(address, false)
        refreshFavorite(address)
    }

    /** After a restore: shows the restored names and trust on devices already in the list, and drops alerts about your own. */
    fun onSettingsRestored() {
        records.keys.forEach { address ->
            val fav = settings.favorite(address)
            val trusted = settings.isTrusted(address)
            records.computeIfPresent(address) { _, r ->
                r.copy(
                    isFavorite = fav != null, nickname = fav?.nickname, isTrusted = trusted,
                    possibleFollower = r.possibleFollower && fav?.owned != true
                )
            }
        }
        settings.favorites.value.filterValues { it.owned }.keys.forEach {
            followerAlerts.remove(it)
            notifiedFollowers.remove(it)
        }
        if (_state.value.isScanning) KeyFinders.startWatching()
        publish()
    }

    /**
     * Signal strength read over a direct connection (see [LinkRssiMonitor]). A tracker that's
     * connected to a phone often stops advertising, so this keeps the finder going.
     */
    fun reportLinkRssi(address: String, rssi: Int) {
        val now = System.currentTimeMillis()
        addSample(RssiPoint(address, now, rssi))
        records.computeIfPresent(address) { _, r ->
            r.copy(rssi = rssi, estimatedDistanceMeters = analyzer.calculateDistance(rssi), lastSeenMs = now)
        }
        settings.favorite(address)?.let { favoritePresence[address] = now }
    }

    private fun addSample(p: RssiPoint) {
        val hist = rssiHistory.getOrPut(p.address) { ArrayDeque() }
        synchronized(hist) {
            hist.addLast(p)
            while (hist.isNotEmpty() && (p.timeMs - hist.first().timeMs > HISTORY_MS || hist.size > 600)) hist.removeFirst()
        }
        _samples.tryEmit(p)
    }

    private fun refreshFavorite(address: String) {
        val fav = settings.favorite(address)
        records.computeIfPresent(address) { _, r -> r.copy(isFavorite = fav != null, nickname = fav?.nickname) }
        publish()
    }

    fun rssiHistory(address: String): List<RssiPoint> =
        rssiHistory[address]?.let { synchronized(it) { it.toList() } } ?: emptyList()

    fun receptionHistory(): List<ReceptionSecond> = reception.history()

    /**
     * Android slows unfiltered scans while the screen is off and needs a moment after starting, so those
     * seconds would look like interference. They're marked and left out.
     */
    private fun receptionValid(now: Long): Boolean {
        val awake = runCatching { appContext.getSystemService(PowerManager::class.java)?.isInteractive }.getOrNull() ?: true
        if (!awake) lastAsleepMs = now
        return _state.value.isScanning && awake && now - scanStartedMs > 5_000 && now - lastAsleepMs > 5_000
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

        // Signal history and advertising rhythm
        addSample(RssiPoint(address, now, result.rssi))
        val times = advTimes.getOrPut(address) { ArrayDeque() }
        val interval = synchronized(times) {
            times.addLast(now)
            while (times.size > 24) times.removeFirst()
            estimateAdvertisingIntervalMs(times.toList())
        }
        ScanLog.record(address, name, result.rssi, now)
        result.scanRecord?.getManufacturerSpecificData(AppleEarbuds.APPLE_COMPANY_ID)?.let {
            EarbudsMonitor.onAdvertisement(it, result.rssi, now)
        }
        reception.record(address, result.rssi, now)
        fixProbe?.record(address, result.rssi)

        // Trackers
        val trackerType = trackerEngine.inspect(name, bytes, parsed?.allServiceUuids.orEmpty(), parsed?.serviceData.orEmpty())
        var flagged = false
        var firstFlag = false
        val previous = records[address]
        val fav = settings.favorite(address)
        val battery = if (trackerType == TrackerType.AIR_TAG) FindMyBattery.decode(bytes) else null
        if (battery != null && fav?.owned == true) settings.setFavoriteBattery(address, battery.name)
        // Your own trackers (the Tile on your keys) don't need "following you" checks or history.
        if (trackerType.isTracker && fav?.owned != true) {
            val fix = LocationHelper.lastFix(appContext)
            val where = fix?.point
            val alert = trackerEngine.recordSighting(address, trackerType, now, where)
            flagged = alert?.isFollowingUser == true
            if (alert != null && flagged) {
                followerAlerts[address] = alert
                firstFlag = notifiedFollowers.add(address)
                if (firstFlag) AlertNotifier.trackerFollowing(appContext, alert, name)
            }
            val last = trackerHistoryLastWrite[address] ?: 0L
            if (now - last > TRACKER_HISTORY_EVERY_MS || firstFlag) {
                if (trackerHistoryLastWrite.size > 500) {
                    trackerHistoryLastWrite.values.removeIf { now - it > TRACKER_HISTORY_EVERY_MS }
                }
                trackerHistoryLastWrite[address] = now
                trackerHistory.record(
                    address, trackerType, now, where, flagged, result.rssi,
                    accuracyM = fix?.accuracyM, fixAgeMs = fix?.let { (now - it.timeMs).coerceAtLeast(0) } ?: 0
                )
            }
        }

        // Favorites and "new device" alerts
        if (fav != null) {
            favoritePresence[address] = now
            leftBehindNotified.remove(address)
            val absentFor = now - (previous?.lastSeenMs ?: fav.lastSeenMs)
            if (settings.alertFavorites.value && absentFor > FAVORITE_ABSENT_MS) {
                AlertNotifier.favoriteNearby(appContext, fav.nickname ?: name ?: address, address)
            }
            if (now - (favoriteLastWrite[address] ?: 0L) > 30_000) {
                favoriteLastWrite[address] = now
                val where = LocationHelper.lastKnown(appContext)
                settings.markFavoriteSeen(address, now, where?.lat, where?.lon)
            }
        }
        if (sessionSeen.add(address)) {
            sessionSeenTotal++
            if (sessionSeen.size > MAX_SESSION_SEEN) sessionSeen.remove(sessionSeen.first())
            if (settings.alertNewDevices.value && previous == null) {
                AlertNotifier.newDevice(appContext, name ?: address, sessionSeenTotal)
            }
        }

        val sensor = parsed?.let { SensorParser.parse(it, name ?: previous?.name, address) }
            ?.mergedWith(previous?.sensor, now) ?: previous?.sensor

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
            possibleFollower = flagged || previous?.possibleFollower == true,
            kind = RadioKind.LE,
            // Govee sends under Nokia's and Apple's numbers, so a sensor's own maker goes first.
            companyName = sensor?.brand ?: AssignedNumbers.company(parsed?.manufacturerId),
            beacon = parsed?.let { BeaconParser.parse(it) } ?: previous?.beacon,
            advIntervalMs = interval,
            isFavorite = fav != null,
            nickname = fav?.nickname,
            battery = battery ?: previous?.battery?.takeIf { previous.trackerType == trackerType },
            sensor = sensor,
            isMeshtastic = parsed?.let(Meshtastic::isMeshtastic) == true || previous?.isMeshtastic == true
        )
    }

    // ---------------------------------------------------------------- classic Bluetooth discovery

    @SuppressLint("MissingPermission")
    fun startClassicDiscovery(): Boolean {
        val adapter = bluetoothAdapter ?: return false
        if (classicReceiver != null) return true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> onClassicFound(intent)
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> stopClassicDiscovery()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        classicReceiver = receiver
        val started = runCatching { adapter.startDiscovery() }.getOrDefault(false)
        if (!started) {
            stopClassicDiscovery()
            return false
        }
        _state.update { it.copy(classicScanning = true) }
        return true
    }

    @SuppressLint("MissingPermission")
    fun stopClassicDiscovery() {
        classicReceiver?.let { runCatching { appContext.unregisterReceiver(it) } }
        classicReceiver = null
        runCatching { bluetoothAdapter?.cancelDiscovery() }
        _state.update { it.copy(classicScanning = false) }
    }

    @SuppressLint("MissingPermission")
    private fun onClassicFound(intent: Intent) {
        val device = intent.bluetoothDevice() ?: return
        val now = System.currentTimeMillis()
        val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
            .takeIf { it != Short.MIN_VALUE.toInt() } ?: -100
        val address = device.address ?: return
        val btClass = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
        val previous = records[address]
        if (previous != null && previous.kind == RadioKind.LE) return // already known over LE
        val fav = settings.favorite(address)
        records[address] = DeviceRecord(
            address = address,
            name = runCatching { device.name }.getOrNull() ?: previous?.name,
            rssi = rssi,
            txPower = null,
            estimatedDistanceMeters = analyzer.calculateDistance(rssi),
            rawHex = "",
            trackerType = TrackerType.STANDARD_BLE,
            firstSeenMs = previous?.firstSeenMs ?: now,
            lastSeenMs = now,
            seenCount = (previous?.seenCount ?: 0) + 1,
            isConnectable = false,
            isTrusted = settings.isTrusted(address),
            possibleFollower = false,
            kind = RadioKind.CLASSIC,
            isFavorite = fav != null,
            nickname = fav?.nickname,
            classicType = btClass?.let { PairedDeviceManager.majorClassLabel(it.majorDeviceClass) }
        )
        publish()
    }

    // ---------------------------------------------------------------- separation alert

    /**
     * Warns once when a favorite that was with you during this scan goes quiet for a while. In a
     * safe place (home, work) it waits: if you then leave without it, the warning comes once you're out.
     */
    private fun checkLeftBehind(now: Long) {
        if (!settings.alertLeftBehind.value) return
        val due = favoritePresence.filter { (address, lastHeard) -> now - lastHeard >= LEFT_BEHIND_MS && address !in leftBehindNotified }
        if (due.isEmpty()) return
        val places = settings.safePlaces.value
        if (places.isNotEmpty() && SafePlaces.containing(places, LocationHelper.lastKnown(appContext)) != null) return
        due.forEach { (address, _) ->
            val fav = settings.favorite(address)
            if (fav == null) {
                favoritePresence.remove(address)
                return@forEach
            }
            leftBehindNotified.add(address)
            AlertNotifier.leftBehind(appContext, fav.nickname ?: address, address, fav.lat, fav.lon)
        }
    }

    // ---------------------------------------------------------------- publishing

    /** Adds this second to the interference history. */
    private fun recordNoise(now: Long, devices: Int) {
        // It takes a full window to hear everyone, so the count is too low just after a start or a wake-up.
        if (now - scanStartedMs > ACTIVE_WINDOW_MS && now - lastAsleepMs > ACTIVE_WINDOW_MS) noiseHistory.second(now, devices)
        if (now - dropsCheckedMs in 0 until DROPS_EVERY_MS) return
        dropsCheckedMs = now
        dropCounter.newDrops(BurstDetector.detect(reception.history(), now)).forEach { noiseHistory.drop(it) }
    }

    private fun publish() {
        val now = System.currentTimeMillis()
        val valid = receptionValid(now)
        reception.tick(now, valid)
        fixProbe?.tick(now, valid)
        records.entries.removeIf {
            val limit = when {
                it.value.kind == RadioKind.CLASSIC -> FORGET_CLASSIC_AFTER_MS
                // Battery sensors can sleep for minutes between packets.
                it.value.sensor != null -> SensorReading.KEEP_MS
                else -> FORGET_AFTER_MS
            }
            now - it.value.lastSeenMs > limit
        }
        rssiHistory.keys.removeIf { !records.containsKey(it) }
        advTimes.keys.removeIf { !records.containsKey(it) }

        val snapshot = records.values.sortedByDescending { it.rssi }
        val active = snapshot.filter {
            it.kind == RadioKind.LE && !it.isTrusted && now - it.lastSeenMs <= ACTIVE_WINDOW_MS
        }
        val report = analyzer.analyze(active.map { RssiSample(it.address, it.rssi) }, now)
        if (valid) recordNoise(now, report.deviceCount)

        _state.update {
            it.copy(
                devices = snapshot,
                report = report,
                followerAlerts = followerAlerts.values.sortedByDescending { a -> a.lastSeenMs }
            )
        }

        if (_state.value.isScanning) {
            checkLeftBehind(now)
            val key = "${report.level}:${report.deviceCount}"
            if (key != lastWidgetKey && now - lastWidgetPush >= WIDGET_MIN_INTERVAL_MS) {
                lastWidgetKey = key
                lastWidgetPush = now
                scope.launch { WidgetUpdater.push(appContext, report.level.name, report.deviceCount) }
            }
        }
    }
}
