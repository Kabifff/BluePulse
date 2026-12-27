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

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.stpaulmesh.bluepulse.domain.InterferenceSourceAnalyzer
import com.stpaulmesh.bluepulse.domain.OwnWifiLink
import com.stpaulmesh.bluepulse.domain.WifiAp
import com.stpaulmesh.bluepulse.domain.WifiBand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap

enum class WifiStatus { OK, NO_PERMISSION, LOCATION_OFF, WIFI_OFF, UNAVAILABLE }

data class WifiState(
    val status: WifiStatus = WifiStatus.UNAVAILABLE,
    val aps: List<WifiAp> = emptyList(),
    val own: OwnWifiLink? = null,
    val lastResultsMs: Long = 0L,
    /** Android refused the last scan request (it allows four every two minutes). */
    val throttled: Boolean = false
)

/**
 * Wi-Fi is the biggest source of interference for Bluetooth, so the interference screen needs to see
 * nearby networks. Runs only while a screen that needs it is open. Android limits apps to four Wi-Fi
 * scans every two minutes; the network this phone is connected to is read live instead.
 */
object WifiScanner {
    private const val SLOW_SCAN_MS = 30_000L
    private const val FAST_SCAN_MS = 5_000L
    private const val STALE_MS = 3 * 60_000L

    private lateinit var appContext: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val history = ConcurrentHashMap<String, ArrayDeque<RssiPoint>>()
    private val lastEmitted = ConcurrentHashMap<String, Long>()

    private var users = 0
    private var fastUsers = 0
    private var loop: Job? = null
    private var receiver: BroadcastReceiver? = null
    private var lastScanRequest = 0L
    /** Set by [seed]: keep the made-up networks instead of reading the radio. */
    @Volatile private var frozen = false

    private val _state = MutableStateFlow(WifiState())
    val state: StateFlow<WifiState> = _state

    /** Wi-Fi signal readings as they arrive, keyed by [key] — used by the finder. */
    private val _samples = MutableSharedFlow<RssiPoint>(extraBufferCapacity = 64)
    val samples: SharedFlow<RssiPoint> = _samples

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun key(bssid: String) = "wifi:${bssid.lowercase()}"

    fun history(bssid: String): List<RssiPoint> =
        history[key(bssid)]?.let { synchronized(it) { it.toList() } } ?: emptyList()

    /** Start scanning for one more screen. [fast] asks for a scan every few seconds (finder). */
    @Synchronized
    fun acquire(fast: Boolean) {
        users++
        if (fast) {
            fastUsers++
            lastScanRequest = 0L
        }
        if (loop?.isActive != true) startLoop()
    }

    @Synchronized
    fun release(fast: Boolean) {
        users = (users - 1).coerceAtLeast(0)
        if (fast) fastUsers = (fastUsers - 1).coerceAtLeast(0)
        if (users == 0) stopLoop()
    }

    /** Re-check permission and Location after the user changed them. */
    fun refresh() = scope.launch { readResults() }

    private val wifiManager: WifiManager?
        get() = appContext.applicationContext.getSystemService(WifiManager::class.java)

    private fun startLoop() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                scope.launch { readResults() }
            }
        }
        ContextCompat.registerReceiver(
            appContext, r, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), ContextCompat.RECEIVER_EXPORTED
        )
        receiver = r
        loop = scope.launch {
            readResults()
            while (isActive) {
                val now = System.currentTimeMillis()
                refreshOwnLink(now)
                val interval = if (fastUsers > 0) FAST_SCAN_MS else SLOW_SCAN_MS
                if (now - lastScanRequest >= interval) {
                    lastScanRequest = now
                    requestScan()
                }
                delay(1_000)
            }
        }
    }

    private fun stopLoop() {
        loop?.cancel()
        loop = null
        receiver?.let { runCatching { appContext.unregisterReceiver(it) } }
        receiver = null
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun locationOn(): Boolean {
        val lm = appContext.getSystemService(LocationManager::class.java) ?: return true
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    @Suppress("DEPRECATION")
    private fun requestScan() {
        if (frozen || !hasLocationPermission()) return
        val ok = runCatching { wifiManager?.startScan() == true }.getOrDefault(false)
        _state.update { it.copy(throttled = !ok && fastUsers > 0) }
    }

    @SuppressLint("MissingPermission")
    private fun readResults() {
        if (frozen) return
        val wm = wifiManager
        val status = when {
            wm == null -> WifiStatus.UNAVAILABLE
            !hasLocationPermission() -> WifiStatus.NO_PERMISSION
            !locationOn() -> WifiStatus.LOCATION_OFF
            else -> WifiStatus.OK
        }
        if (status != WifiStatus.OK || wm == null) {
            _state.update { it.copy(status = status, aps = emptyList()) }
            return
        }
        val results = runCatching { wm.scanResults }.getOrNull().orEmpty()
        val now = System.currentTimeMillis()
        val bootNowUs = SystemClock.elapsedRealtime() * 1000
        val aps = results.mapNotNull { r ->
            val bssid = r.BSSID ?: return@mapNotNull null
            val ageMs = ((bootNowUs - r.timestamp) / 1000).coerceAtLeast(0)
            if (ageMs > STALE_MS) return@mapNotNull null
            toAp(r, bssid, now - ageMs)
        }
        for (ap in aps) {
            val k = key(ap.bssid)
            val last = lastEmitted[k]
            if (last == null || ap.lastSeenMs > last + 500) {
                lastEmitted[k] = ap.lastSeenMs
                addSample(RssiPoint(k, ap.lastSeenMs, ap.rssi))
            }
        }
        val finalStatus = if (aps.isEmpty() && !wm.isWifiEnabled) WifiStatus.WIFI_OFF else WifiStatus.OK
        // Forget networks we've walked away from, unless a finder may still be drawing them.
        history.entries.removeIf { (_, h) -> synchronized(h) { h.isEmpty() || now - h.last().timeMs > STALE_MS } }
        lastEmitted.values.removeIf { now - it > 2 * STALE_MS }
        _state.update { it.copy(status = finalStatus, aps = aps, lastResultsMs = now) }
    }

    @Suppress("DEPRECATION")
    private fun toAp(r: ScanResult, bssid: String, seenMs: Long): WifiAp {
        val width = when (r.channelWidth) {
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ, ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
            5 -> 320 // CHANNEL_WIDTH_320MHZ (Android 13)
            else -> 20
        }
        val center = if (width > 20 && r.centerFreq0 > 0) r.centerFreq0 else r.frequency
        val load = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            r.informationElements.firstOrNull { it.id == BSS_LOAD_ID }?.let { ie ->
                val buf = ie.bytes.duplicate()
                val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                WifiBand.parseBssLoad(bytes)
            }
        } else null
        return WifiAp(
            bssid = bssid,
            ssid = r.SSID.orEmpty(),
            frequencyMhz = r.frequency,
            rssi = r.level,
            widthMhz = width,
            centerMhz = center,
            channelUtilization = load?.utilizationPercent,
            stationCount = load?.stations,
            lastSeenMs = seenMs
        )
    }

    /** The connected network's signal updates every few seconds, without the scan limit. */
    @Suppress("DEPRECATION")
    private fun refreshOwnLink(now: Long) {
        if (frozen) return
        val info = runCatching { wifiManager?.connectionInfo }.getOrNull()
        val own = if (info != null && info.frequency > 0 && info.rssi > -127) {
            OwnWifiLink(
                ssid = info.ssid?.removeSurrounding("\""),
                bssid = info.bssid,
                frequencyMhz = info.frequency,
                rssi = info.rssi
            )
        } else null
        val bssid = own?.bssid?.takeIf { it != InterferenceSourceAnalyzer.HIDDEN_BSSID }
        if (bssid != null && own?.rssi != null) addSample(RssiPoint(key(bssid), now, own.rssi))
        if (own != _state.value.own) _state.update { it.copy(own = own) }
    }

    private fun addSample(p: RssiPoint) {
        val h = history.getOrPut(p.address) { ArrayDeque() }
        synchronized(h) {
            h.addLast(p)
            while (h.isNotEmpty() && (p.timeMs - h.first().timeMs > 2 * 60_000 || h.size > 600)) h.removeFirst()
        }
        _samples.tryEmit(p)
    }

    /** The router's address (its default gateway), to open its settings page in the browser. */
    fun routerAddress(): String? = runCatching {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return null
        val props = cm.getLinkProperties(cm.activeNetwork) ?: return null
        props.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
    }.getOrNull()

    /** For store screenshots. */
    internal fun seed(state: WifiState) {
        frozen = true
        _state.value = state
    }

    private const val BSS_LOAD_ID = 11
}
