/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

// ============================================================================ inputs

/** A Wi-Fi access point the phone heard. Plain data so it can be unit tested. */
data class WifiAp(
    val bssid: String,
    val ssid: String,
    val frequencyMhz: Int,
    val rssi: Int,
    val widthMhz: Int = 20,
    /** Center of the whole channel. For a 40 MHz channel this sits between the two halves. */
    val centerMhz: Int = frequencyMhz,
    /** How busy the access point says its channel is (0–100 %), from its BSS Load element, if it sends one. */
    val channelUtilization: Int? = null,
    val stationCount: Int? = null,
    val lastSeenMs: Long = 0L
) {
    val channel: Int get() = WifiBand.channelOf(frequencyMhz)
    val is24GHz: Boolean get() = frequencyMhz in 2400..2500
    val lowMhz: Int get() = centerMhz - widthMhz / 2
    val highMhz: Int get() = centerMhz + widthMhz / 2
    val displayName: String get() = ssid.ifBlank { "Hidden network" }
}

/** The Wi-Fi network this phone is connected to, if any. */
data class OwnWifiLink(val ssid: String?, val bssid: String?, val frequencyMhz: Int, val rssi: Int?) {
    val is24GHz: Boolean get() = frequencyMhz in 2400..2500
}

/** A Bluetooth device that might be adding to the traffic. */
data class BleEmitter(
    val address: String,
    val name: String,
    val rssi: Int,
    val advIntervalMs: Long?,
    val classic: Boolean = false,
    val maker: String? = null
)

/** Packets the scanner received in one second. Device addresses are kept as hash codes to save memory. */
data class ReceptionSecond(
    val epochSec: Long,
    val packets: Int,
    val rssiSum: Long,
    val devices: Set<Int>,
    /** False when the scan wasn't running normally (screen off, scan restarting), so the second is ignored. */
    val valid: Boolean = true
)

data class BssLoad(val stations: Int, val utilizationPercent: Int)

object WifiBand {
    /** Bluetooth uses 2402–2480 MHz. */
    const val BT_LOW_MHZ = 2400
    const val BT_HIGH_MHZ = 2484

    /** The three Bluetooth LE advertising channels (used for finding and pairing). */
    val BLE_ADVERTISING = listOf(37 to 2402, 38 to 2426, 39 to 2480)

    /** Wi-Fi channels that don't overlap each other in the 2.4 GHz band. */
    val CLEAN_CHANNELS = listOf(1, 6, 11)

    fun channelOf(freqMhz: Int): Int = when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
        freqMhz in 5000..5895 -> (freqMhz - 5000) / 5
        freqMhz in 5925..7125 -> (freqMhz - 5950) / 5
        else -> 0
    }

    fun frequencyOf24(channel: Int): Int = if (channel == 14) 2484 else 2407 + channel * 5

    fun bandLabel(freqMhz: Int): String = when {
        freqMhz < 3000 -> "2.4 GHz"
        freqMhz < 5925 -> "5 GHz"
        else -> "6 GHz"
    }

    /** Reads the BSS Load element (ID 11): station count, then channel utilization out of 255. */
    fun parseBssLoad(bytes: ByteArray): BssLoad? {
        if (bytes.size < 3) return null
        val stations = (bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8)
        val utilization = ((bytes[2].toInt() and 0xFF) * 100 + 127) / 255
        return BssLoad(stations, utilization)
    }
}

// ============================================================================ reception (unseen interference)

/**
 * Counts Bluetooth packets per second. Microwaves, USB 3 gear and wireless cameras don't show up in any
 * scan, but while they're running the phone suddenly hears far fewer packets from devices that are
 * still there. Those dips are what [BurstDetector] looks for.
 */
class ReceptionMeter(private val keepSeconds: Int = 600) {
    private val lock = Any()
    private var bucketSec = -1L
    private var packets = 0
    private var rssiSum = 0L
    private val devices = HashSet<Int>()
    private val history = ArrayDeque<ReceptionSecond>()
    /** What the last [tick] said; seconds closed by an arriving packet use it too. */
    private var validNow = true

    fun record(address: String, rssi: Int, nowMs: Long) = synchronized(lock) {
        val sec = nowMs / 1000
        if (bucketSec < 0) bucketSec = sec
        if (sec != bucketSec) closeUntil(sec, validNow)
        packets++
        rssiSum += rssi
        devices += address.hashCode()
    }

    /** Called once a second: closes every finished second, adding empty ones if nothing was heard. */
    fun tick(nowMs: Long, valid: Boolean) = synchronized(lock) {
        validNow = valid
        val sec = nowMs / 1000
        if (bucketSec < 0) {
            bucketSec = sec
            return@synchronized
        }
        if (sec > bucketSec) closeUntil(sec, valid)
    }

    fun history(): List<ReceptionSecond> = synchronized(lock) { history.toList() }

    /** A new scan is starting: keep the history, but don't count the time it was stopped as silence. */
    fun restart() = synchronized(lock) {
        bucketSec = -1L
        packets = 0
        rssiSum = 0
        devices.clear()
    }

    fun reset() = synchronized(lock) {
        history.clear()
        bucketSec = -1L
        packets = 0
        rssiSum = 0
        devices.clear()
    }

    private fun closeUntil(sec: Long, valid: Boolean) {
        // Long gaps mean the scan wasn't running; record at most a few empty seconds.
        var s = bucketSec
        while (s < sec && s < bucketSec + 5) {
            history.addLast(
                if (s == bucketSec) ReceptionSecond(s, packets, rssiSum, devices.toSet(), valid)
                else ReceptionSecond(s, 0, 0, emptySet(), valid)
            )
            s++
        }
        while (history.size > keepSeconds) history.removeFirst()
        bucketSec = sec
        packets = 0
        rssiSum = 0
        devices.clear()
    }
}

data class ReceptionBurst(val startMs: Long, val endMs: Long, val lossPercent: Int, val ongoing: Boolean) {
    val durationSec: Int get() = ((endMs - startMs) / 1000).toInt()
}

data class ReceptionNow(val packetsPerSecond: Double, val normalPerSecond: Double) {
    val percentOfNormal: Int get() = (packetsPerSecond / normalPerSecond * 100).roundToInt().coerceIn(0, 200)
}

object BurstDetector {
    private const val WARMUP_SECONDS = 20
    private const val BASELINE_SECONDS = 60
    private const val MIN_BASELINE = 6.0
    private const val DROP_RATIO = 0.45
    private const val MIN_BURST_SECONDS = 3
    private const val RETURN_RATIO = 0.5
    private const val WALKED_AWAY_DB = 8.0

    /**
     * Finds stretches where reception fell below about half of normal for 3 s or more, and the same
     * devices were heard again afterwards (so they didn't just leave). If the packets that did get through
     * were much weaker, the phone was probably carried away from the devices, so that doesn't count.
     */
    fun detect(history: List<ReceptionSecond>, nowMs: Long): List<ReceptionBurst> {
        val v = history.filter { it.valid }
        if (v.size < WARMUP_SECONDS + MIN_BURST_SECONDS) return emptyList()
        val out = mutableListOf<ReceptionBurst>()
        var i = WARMUP_SECONDS
        while (i < v.size) {
            val base = baseline(v, i)
            if (base < MIN_BASELINE || v[i].packets >= DROP_RATIO * base) {
                i++
                continue
            }
            val limit = DROP_RATIO * base
            var end = i
            var j = i
            while (j + 1 < v.size && v[j + 1].epochSec - v[j].epochSec <= 2) {
                if (v[j + 1].packets < limit) {
                    j++
                    end = j
                } else if (j + 2 < v.size && v[j + 2].packets < limit && v[j + 2].epochSec - v[j + 1].epochSec <= 2) {
                    j += 2 // one good second inside a burst doesn't end it
                    end = j
                } else break
            }
            val length = v[end].epochSec - v[i].epochSec + 1
            if (length >= MIN_BURST_SECONDS) {
                val run = v.subList(i, end + 1)
                val loss = ((1 - run.map { it.packets }.average() / base) * 100).roundToInt().coerceIn(0, 100)
                val before = v.subList(max(0, i - 10), i)
                val after = v.subList(end + 1, min(v.size, end + 11)).filter { it.epochSec <= v[end].epochSec + 12 }
                val walkedAway = meanRssi(before)?.let { b -> meanRssi(run)?.let { r -> r < b - WALKED_AWAY_DB } } ?: false
                val ongoing = after.isEmpty() && nowMs / 1000 - v[end].epochSec <= 3
                val beforeDevices = before.flatMap { it.devices }.toSet()
                val returned = if (after.size >= 3 && beforeDevices.isNotEmpty()) {
                    val afterDevices = after.flatMap { it.devices }.toSet()
                    beforeDevices.count { it in afterDevices }.toDouble() / beforeDevices.size
                } else null
                if (!walkedAway && (ongoing || (returned != null && returned >= RETURN_RATIO))) {
                    out += ReceptionBurst(v[i].epochSec * 1000, (v[end].epochSec + 1) * 1000, loss, ongoing)
                }
            }
            i = end + 1
        }
        return out
    }

    /** Packets per second over the last few seconds compared with the minute before. */
    fun current(history: List<ReceptionSecond>, nowMs: Long): ReceptionNow? {
        val v = history.filter { it.valid }
        if (v.size < WARMUP_SECONDS) return null
        if (nowMs / 1000 - v.last().epochSec > 5) return null
        val recent = v.takeLast(3)
        val normal = baseline(v, v.size - 3)
        if (normal < 3.0) return null
        return ReceptionNow(recent.map { it.packets }.average(), normal)
    }

    private fun baseline(v: List<ReceptionSecond>, index: Int): Double {
        val window = v.subList(max(0, index - BASELINE_SECONDS), index).map { it.packets }.sorted()
        if (window.isEmpty()) return 0.0
        val mid = window.size / 2
        return if (window.size % 2 == 1) window[mid].toDouble() else (window[mid - 1] + window[mid]) / 2.0
    }

    private fun meanRssi(seconds: List<ReceptionSecond>): Double? {
        val packets = seconds.sumOf { it.packets }
        return if (packets == 0) null else seconds.sumOf { it.rssiSum }.toDouble() / packets
    }
}

// ============================================================================ outputs

enum class SourceKind(val label: String) {
    OWN_WIFI("Your Wi-Fi"),
    WIFI("Wi-Fi"),
    BLUETOOTH("Bluetooth"),
    CROWD("Bluetooth crowd"),
    BURSTS("Unseen source")
}

enum class Impact(val label: String) {
    HIGH("High impact"), MEDIUM("Medium impact"), LOW("Low impact");

    companion object {
        fun of(score: Int): Impact = when {
            score >= 60 -> HIGH
            score >= 30 -> MEDIUM
            else -> LOW
        }
    }
}

/** One-tap fixes the app can start for the user. */
enum class FixAction(val label: String) {
    OPEN_WIFI_SETTINGS("Open Wi-Fi settings"),
    OPEN_ROUTER_PAGE("Open router settings"),
    MARK_TRUSTED("Mark as mine")
}

/** How to walk to a source. */
sealed interface FindTarget {
    data class Bluetooth(val address: String) : FindTarget
    data class Wifi(val bssid: String) : FindTarget
    /** Things no scan can name: follow the reception meter instead. */
    data object Reception : FindTarget
}

data class InterferenceSource(
    val id: String,
    val kind: SourceKind,
    val title: String,
    val detail: String,
    val score: Int,
    val fixes: List<String>,
    val find: FindTarget?,
    val actions: List<FixAction> = emptyList()
) {
    val impact: Impact get() = Impact.of(score)
}

data class Suspect(val name: String, val fix: String)

data class SourcesReport(
    val level: InterferenceLevel,
    val headline: String,
    val sources: List<InterferenceSource>,
    /** Every 2.4 GHz network heard, for the band map. */
    val wifi24: List<WifiAp>,
    val bluetoothCount: Int,
    /** The quietest of channels 1, 6 and 11 for your own router, when other networks are around. */
    val bestChannel: Int?,
    val channelLoad: Map<Int, Double>,
    val reception: ReceptionNow?,
    val bursts: List<ReceptionBurst>,
    val ownLink: OwnWifiLink?,
    /** BSSIDs that look like the user's own router (connected network and its other bands). */
    val ownBssids: Set<String>
)

// ============================================================================ analyzer

/**
 * Works out what is most likely disturbing Bluetooth nearby, ranks it, and says how to find and fix each
 * source. Phones can't see raw radio energy, so this uses what the radios do report: Wi-Fi networks
 * (strength, channel, width and how busy they say they are), Bluetooth devices (strength and how often
 * they transmit) and sudden drops in how many packets get through.
 */
class InterferenceSourceAnalyzer(private val deviceWord: String = "phone") {

    fun analyze(
        bluetooth: List<BleEmitter>,
        wifi: List<WifiAp>,
        own: OwnWifiLink?,
        reception: List<ReceptionSecond>,
        nowMs: Long = System.currentTimeMillis()
    ): SourcesReport {
        val freshWifi = wifi.filter { it.lastSeenMs == 0L || nowMs - it.lastSeenMs <= WIFI_STALE_MS }
        val wifi24 = freshWifi.filter { it.is24GHz }.sortedByDescending { it.rssi }
        val connected = own?.let { link -> findConnected(link, freshWifi) }
        val ownBssids = ownRouterBssids(own, connected, freshWifi)
        val channelLoad = channelLoad(wifi24.filter { it.bssid !in ownBssids })
        val othersAround = wifi24.any { it.bssid !in ownBssids && wifiScore(it) > 0 }
        val best = if (othersAround) bestChannel(channelLoad, connected?.takeIf { it.is24GHz }?.channel) else null
        val bursts = BurstDetector.detect(reception, nowMs).filter { nowMs - it.endMs <= BURST_WINDOW_MS }
        val now = BurstDetector.current(reception, nowMs)

        val sources = mutableListOf<InterferenceSource>()

        // ---- This phone's own Wi-Fi link
        var ownApHandled: String? = null
        if (own != null && own.is24GHz) {
            val sibling = fiveGhzSibling(own, connected, freshWifi)
            val apScore = connected?.let { wifiScore(it) } ?: 0
            val width = connected?.widthMhz ?: 20
            val channel = connected?.channel ?: WifiBand.channelOf(own.frequencyMhz)
            ownApHandled = connected?.bssid
            val name = own.ssid?.takeIf { it.isNotBlank() && it != UNKNOWN_SSID } ?: connected?.ssid?.takeIf { it.isNotBlank() }
            sources += InterferenceSource(
                id = "own-wifi",
                kind = SourceKind.OWN_WIFI,
                title = "This $deviceWord's Wi-Fi is on 2.4 GHz" + (name?.let { " (“$it”)" } ?: ""),
                detail = listOfNotNull(
                    "Channel $channel",
                    (connected?.rssi ?: own.rssi)?.let { "$it dBm" },
                    if (width >= 40) "$width MHz wide" else null,
                    connected?.channelUtilization?.let { "$it% busy" }
                ).joinToString(" · ") + ". Wi-Fi and Bluetooth share this $deviceWord's antenna and take turns on the same band.",
                score = max(OWN_WIFI_SCORE + if (width >= 40) 10 else 0, apScore).coerceAtMost(100),
                fixes = buildList {
                    if (sibling != null) {
                        add("Connect this $deviceWord to “${sibling.displayName}” (${WifiBand.bandLabel(sibling.frequencyMhz)}) instead. It's the same router on a band Bluetooth doesn't use.")
                    } else {
                        add("Connect this $deviceWord to a 5 GHz network if your router has one (often the same name ending in 5G). Bluetooth doesn't use 5 GHz.")
                    }
                    if (width >= 40) add("In your router's settings, set the 2.4 GHz channel width to 20 MHz. At $width MHz it covers about half of the band Bluetooth hops across.")
                    if (best != null && best != channel) add("Set your router's 2.4 GHz channel to $best, the quietest here (it's on $channel now).")
                    add("To test it: turn Wi-Fi off for a minute. If the Bluetooth trouble stops, Wi-Fi was the cause.")
                    add("Keep the router at least 1–2 m (3–6 ft) from Bluetooth speakers, headphones and their source.")
                },
                find = connected?.let { FindTarget.Wifi(it.bssid) },
                actions = listOf(FixAction.OPEN_WIFI_SETTINGS, FixAction.OPEN_ROUTER_PAGE)
            )
        }

        // ---- Wi-Fi networks on 2.4 GHz
        for (ap in wifi24) {
            if (ap.bssid == ownApHandled) continue
            val score = wifiScore(ap)
            if (score < MIN_WIFI_SCORE) continue
            val mine = ap.bssid in ownBssids
            sources += InterferenceSource(
                id = "wifi:${ap.bssid}",
                kind = SourceKind.WIFI,
                title = if (mine) "Your router's 2.4 GHz network “${ap.displayName}”" else "Wi-Fi “${ap.displayName}”",
                detail = listOfNotNull(
                    "${ap.rssi} dBm",
                    "channel ${ap.channel}",
                    if (ap.widthMhz >= 40) "${ap.widthMhz} MHz wide" else null,
                    ap.channelUtilization?.let { "$it% busy" },
                    ap.stationCount?.takeIf { it > 0 }?.let { "$it device${if (it == 1) "" else "s"} on it" },
                    if (ap.coversAdvertisingChannel()) "overlaps a Bluetooth pairing channel" else null
                ).joinToString(" · "),
                score = score,
                fixes = wifiFixes(ap, mine, best),
                find = FindTarget.Wifi(ap.bssid),
                actions = if (mine) listOf(FixAction.OPEN_ROUTER_PAGE) else emptyList()
            )
        }

        // ---- Individual Bluetooth devices
        val bleScored = bluetooth.map { it to bleScore(it) }.sortedByDescending { it.second }
        bleScored.filter { it.second >= MIN_BLE_SCORE }.take(MAX_BLE_SOURCES).forEach { (d, score) ->
            val pps = d.advIntervalMs?.takeIf { it > 0 }?.let { 1000.0 / it }
            sources += InterferenceSource(
                id = "ble:${d.address}",
                kind = SourceKind.BLUETOOTH,
                title = d.name,
                detail = listOfNotNull(
                    "${d.rssi} dBm",
                    pps?.let { "sends about ${it.roundToInt().coerceAtLeast(1)} packet${if (it.roundToInt() <= 1) "" else "s"} a second" },
                    if (d.classic) "classic Bluetooth, in pairing mode" else null,
                    d.maker
                ).joinToString(" · "),
                score = score,
                fixes = bleFixes(d, pps),
                find = FindTarget.Bluetooth(d.address),
                actions = listOf(FixAction.MARK_TRUSTED)
            )
        }

        // ---- The crowd as a whole
        val le = bluetooth.filter { !it.classic }
        val estimatedPps = le.sumOf { e -> e.advIntervalMs?.takeIf { it > 0 }?.let { 1000.0 / it } ?: DEFAULT_PPS }
        val pps = now?.normalPerSecond?.takeIf { it > 0 } ?: estimatedPps
        if (le.size >= CROWD_MIN_DEVICES || pps >= CROWD_MIN_PPS) {
            val loudest = bleScored.filter { !it.first.classic }.take(3).joinToString(", ") { it.first.name }
            sources += InterferenceSource(
                id = "crowd",
                kind = SourceKind.CROWD,
                title = "${le.size} Bluetooth devices nearby",
                detail = "Together they send about ${pps.roundToInt()} packets a second on the three channels used for finding and pairing." +
                    if (loudest.isNotEmpty()) " Busiest: $loudest." else "",
                score = (pps / 8).roundToInt().coerceIn(0, 75),
                fixes = listOf(
                    "A crowd mostly slows down finding and pairing devices. Once connected, headphones and keyboards hop across 37 other channels and usually ride it out.",
                    "Pair new devices away from the crowd, or closer to the $deviceWord.",
                    "Turn off Bluetooth on gadgets you aren't using, and mark your own devices as yours so Blue Pulse leaves them out.",
                    "Beacons you control: set their advertising interval to 500–1000 ms."
                ),
                find = null
            )
        }

        // ---- Things no scan can name
        if (bursts.isNotEmpty()) {
            val ongoing = bursts.any { it.ongoing }
            val worst = bursts.maxOf { it.lossPercent }
            val longest = bursts.maxOf { it.durationSec }
            sources += InterferenceSource(
                id = "bursts",
                kind = SourceKind.BURSTS,
                title = if (ongoing) "Interference happening right now" else "Interference Blue Pulse can't name",
                detail = (if (ongoing) "Bluetooth reception just dropped sharply. " else "") +
                    "Reception fell ${bursts.size} time${if (bursts.size == 1) "" else "s"} in the last 10 minutes " +
                    "(worst: $worst% of packets lost, longest ${formatSeconds(longest)}). The same devices were heard " +
                    "again afterwards, so something blocked the band rather than devices leaving. Microwave ovens, " +
                    "USB 3 gear and wireless cameras cause this, and no radio app can see them directly.",
                score = (BURST_BASE_SCORE + 10 * bursts.size + if (ongoing) 15 else 0).coerceAtMost(90),
                fixes = listOf(
                    "Think back: was a microwave running, or was a USB 3 drive, hub or dock in use, at those times?",
                    "Use Find to open the reception meter, then carry the $deviceWord toward each suspect while it's running. Reception gets worse as you get closer to the culprit."
                ) + UNSEEN_SUSPECTS.take(3).map { "${it.name}: ${it.fix}" },
                find = FindTarget.Reception
            )
        }

        val ranked = sources.sortedWith(compareByDescending<InterferenceSource> { it.score }.thenBy { it.kind.ordinal })
        val highs = ranked.count { it.impact == Impact.HIGH }
        val top = ranked.firstOrNull()?.score ?: 0
        val level = when {
            top >= 80 || highs >= 2 -> InterferenceLevel.SEVERE
            highs >= 1 -> InterferenceLevel.HIGH
            top >= 30 -> InterferenceLevel.MEDIUM
            else -> InterferenceLevel.LOW
        }
        val headline = when {
            ranked.isEmpty() -> "Nothing nearby looks likely to disturb Bluetooth."
            ranked.first().impact == Impact.LOW -> "Only minor sources nearby. The biggest is ${ranked.first().title}."
            else -> "Biggest source: ${ranked.first().title}."
        }

        return SourcesReport(
            level = level,
            headline = headline,
            sources = ranked,
            wifi24 = wifi24,
            bluetoothCount = bluetooth.size,
            bestChannel = best,
            channelLoad = channelLoad,
            reception = now,
            bursts = bursts,
            ownLink = own,
            ownBssids = ownBssids
        )
    }

    // ---------------------------------------------------------------- scoring

    /** 0–100. A strong, wide, busy 2.4 GHz network next to you scores high; a faint neighbor scores low. */
    fun wifiScore(ap: WifiAp): Int {
        if (!ap.is24GHz) return 0
        val strength = ((ap.rssi + 85) / 40.0).coerceIn(0.0, 1.0)
        val width = if (ap.widthMhz >= 40) 1.7 else 1.0
        val busy = ap.channelUtilization?.let { 0.5 + it.coerceIn(0, 100) / 100.0 * 1.5 } ?: 1.0
        return (strength * width * busy * 65).roundToInt().coerceIn(0, 100)
    }

    /** 0–45. One Bluetooth device only uses a sliver of airtime, so on its own it never ranks as high. */
    fun bleScore(d: BleEmitter): Int {
        val strength = ((d.rssi + 90) / 50.0).coerceIn(0.0, 1.0)
        val chatter = if (d.classic) 0.4 else d.advIntervalMs?.takeIf { it > 0 }
            ?.let { (30.0 / it).pow(0.45).coerceAtMost(1.0) } ?: 0.3
        return (strength * chatter * 45).roundToInt()
    }

    private fun WifiAp.coversAdvertisingChannel(): Boolean =
        WifiBand.BLE_ADVERTISING.any { (_, f) -> f - 1 > lowMhz && f + 1 < highMhz }

    // ---------------------------------------------------------------- channels

    private fun channelLoad(others: List<WifiAp>): Map<Int, Double> = WifiBand.CLEAN_CHANNELS.associateWith { ch ->
        val center = WifiBand.frequencyOf24(ch)
        others.sumOf { ap ->
            val overlap = (min(center + 10, ap.highMhz) - max(center - 10, ap.lowMhz)).coerceAtLeast(0)
            val strength = ((ap.rssi + 90) / 45.0).coerceIn(0.0, 1.0)
            val busy = ap.channelUtilization?.let { 0.5 + it / 100.0 * 1.5 } ?: 1.0
            overlap / 20.0 * strength * busy
        }
    }

    private fun bestChannel(load: Map<Int, Double>, current: Int?): Int? {
        if (load.isEmpty()) return null
        val min = load.values.min()
        val candidates = load.filterValues { it - min < 0.05 }.keys
        return if (current != null && current in candidates) current else candidates.min()
    }

    // ---------------------------------------------------------------- own router

    private fun findConnected(link: OwnWifiLink, wifi: List<WifiAp>): WifiAp? {
        val bssid = link.bssid?.lowercase()?.takeIf { it.isNotBlank() && it != HIDDEN_BSSID }
        if (bssid != null) wifi.firstOrNull { it.bssid.lowercase() == bssid }?.let { return it }
        val ssid = link.ssid?.takeIf { it.isNotBlank() && it != UNKNOWN_SSID } ?: return null
        return wifi.filter { it.ssid == ssid && it.frequencyMhz == link.frequencyMhz }.maxByOrNull { it.rssi }
    }

    private fun ownRouterBssids(link: OwnWifiLink?, connected: WifiAp?, wifi: List<WifiAp>): Set<String> {
        if (link == null) return emptySet()
        val out = mutableSetOf<String>()
        connected?.let { out += it.bssid }
        val name = normalizedName(link.ssid?.takeIf { it != UNKNOWN_SSID } ?: connected?.ssid)
        if (name != null) wifi.filter { normalizedName(it.ssid) == name }.forEach { out += it.bssid }
        return out
    }

    private fun fiveGhzSibling(link: OwnWifiLink, connected: WifiAp?, wifi: List<WifiAp>): WifiAp? {
        val name = normalizedName(link.ssid?.takeIf { it != UNKNOWN_SSID } ?: connected?.ssid) ?: return null
        return wifi.filter { !it.is24GHz && normalizedName(it.ssid) == name }.maxByOrNull { it.rssi }
    }

    /** "Fergusons", "Fergusons-5G" and "FERGUSONS_5GHz" all become "fergusons". */
    private fun normalizedName(ssid: String?): String? {
        val s = ssid?.lowercase()?.filter { it.isLetterOrDigit() } ?: return null
        val trimmed = s.removeSuffix("5ghz").removeSuffix("24ghz").removeSuffix("5g").removeSuffix("24g").removeSuffix("2g")
        return trimmed.ifBlank { null }
    }

    // ---------------------------------------------------------------- advice

    private fun wifiFixes(ap: WifiAp, mine: Boolean, best: Int?): List<String> = buildList {
        if (mine) {
            add("Put phones, laptops and TVs on your router's 5 GHz network so less traffic shares the band with Bluetooth.")
            if (ap.widthMhz >= 40) add("In the router's settings, set the 2.4 GHz channel width to 20 MHz. At ${ap.widthMhz} MHz it covers about half of the band Bluetooth hops across.")
            if (best != null && best != ap.channel) add("Set its 2.4 GHz channel to $best, the quietest here (it's on ${ap.channel} now).")
            add("If nothing in your home needs 2.4 GHz, you can turn that band off. Many smart plugs and cameras do need it, so check first.")
            add("Keep the router at least 1–2 m (3–6 ft) from Bluetooth speakers, headphones and their source.")
        } else {
            add("Tap Find to see which way it is, then move your Bluetooth device and whatever it connects to away from that side, or closer to each other.")
            if (ap.widthMhz >= 40) add("It uses a ${ap.widthMhz} MHz-wide channel, which covers about half of the band Bluetooth hops across. If it's yours, set its 2.4 GHz channel width to 20 MHz.")
            if (best != null && best != ap.channel) add("If it's yours, move it to channel $best, the quietest here. If it's a neighbor's, put your own router on channel $best to stay clear of it.")
            add("If it's yours, connect what you can to its 5 GHz band instead.")
        }
    }

    private fun bleFixes(d: BleEmitter, pps: Double?): List<String> = buildList {
        add("Tap Find to walk to it with the direction pointer.")
        add("If it's yours and you aren't using it, switch it off, or move it away from the device that's having trouble.")
        if (d.classic) add("It's in pairing (discoverable) mode, so it answers every scan. Take it out of pairing mode once it's paired.")
        if (pps != null && pps >= 10) add("It sends about ${pps.roundToInt()} packets a second. If it's a beacon you control, set its advertising interval to 500–1000 ms; that also saves battery.")
        add("If it's yours and causing no trouble, tap Mark as mine and Blue Pulse will leave it out.")
    }

    companion object {
        const val UNKNOWN_SSID = "<unknown ssid>"
        const val HIDDEN_BSSID = "02:00:00:00:00:00"
        private const val WIFI_STALE_MS = 3 * 60_000L
        private const val BURST_WINDOW_MS = 10 * 60_000L
        private const val MIN_WIFI_SCORE = 8
        private const val MIN_BLE_SCORE = 12
        private const val MAX_BLE_SOURCES = 6
        private const val OWN_WIFI_SCORE = 65
        private const val CROWD_MIN_DEVICES = 10
        private const val CROWD_MIN_PPS = 120.0
        private const val DEFAULT_PPS = 4.0
        private const val BURST_BASE_SCORE = 40

        /** Common interference sources that no scan can identify, with what to do about each. */
        val UNSEEN_SUSPECTS = listOf(
            Suspect(
                "Microwave oven",
                "Leaks 2.4 GHz energy while it runs. Keep Bluetooth gear a few meters away, out of line with the door. If it knocks out Wi-Fi and Bluetooth across the house, have the door seal checked."
            ),
            Suspect(
                "USB 3 ports, hubs, docks and drives",
                "Give off noise in the 2.4 GHz band. Plug Bluetooth dongles and mouse/keyboard receivers into a USB 2 port, or use a short USB extension cable to move them away from USB 3 gear."
            ),
            Suspect(
                "Wireless cameras, video senders and baby monitors",
                "Many stream video non-stop on 2.4 GHz. Switch them to 5 GHz if they can, or move them away from your Bluetooth devices."
            ),
            Suspect(
                "Wireless mice, keyboards and game controllers with USB receivers",
                "They share the band too. Keep each receiver close to its device, using a USB extension cable if needed."
            ),
            Suspect(
                "Cordless phones marked 2.4 GHz",
                "Older models share the band. DECT 6.0 phones use 1.9 GHz and don't interfere."
            ),
            Suspect(
                "Things in the way",
                "Bodies, metal, mirrors, fish tanks and walls weaken Bluetooth, which makes any interference worse. Keep the phone on the same side of your body as your earbuds or watch."
            )
        )

        fun formatSeconds(seconds: Int): String =
            if (seconds < 90) "$seconds s" else "${(seconds / 60.0).roundToInt()} min"
    }
}
