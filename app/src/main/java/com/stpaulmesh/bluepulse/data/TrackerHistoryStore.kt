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

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.TrackerDetectorEngine
import com.stpaulmesh.bluepulse.domain.TrackerType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * A stretch of time a tracker was heard in one place, with no gap over [TrackerHistoryStore.VISIT_GAP_MS].
 * [where] is the phone's position, null if it wasn't known.
 */
data class TrackerVisit(
    val firstMs: Long,
    val lastMs: Long,
    /** Times it was written down, at most once every 30 seconds. */
    val count: Int = 1,
    /** The strongest signal written down, in dBm. */
    val rssi: Int? = null,
    val where: GeoPoint? = null,
    /** How far off [where] may be, in meters. */
    val accuracyM: Int? = null,
    /** How old the position already was when the tracker was heard. */
    val fixAgeMs: Long = 0
)

data class TrackerHistoryEntry(
    val address: String,
    val type: TrackerType,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val timesSeen: Int,
    val places: List<GeoPoint>,
    val flagged: Boolean,
    /** Oldest first. Empty for trackers recorded before Blue Pulse 1.8, which kept places without their times. */
    val visits: List<TrackerVisit> = emptyList()
)

internal fun TrackerHistoryEntry.toJson(): JSONObject = JSONObject().apply {
    put("address", address)
    put("type", type.name)
    put("first", firstSeenMs)
    put("last", lastSeenMs)
    put("count", timesSeen)
    put("flagged", flagged)
    put("places", JSONArray().apply {
        places.forEach { p -> put(JSONArray().put(p.lat).put(p.lon)) }
    })
    if (visits.isNotEmpty()) put("visits", JSONArray(visits.map { it.toJson() }))
}

/** A plain list instead of names, since there can be thousands: first, last, count, rssi, lat, lon, accuracy, age. */
private fun TrackerVisit.toJson(): JSONArray = JSONArray().put(firstMs).put(lastMs).put(count).put(rssi ?: JSONObject.NULL).apply {
    where?.let { put(it.lat).put(it.lon).put(accuracyM ?: JSONObject.NULL).put(fixAgeMs) }
}

private fun trackerVisitFromJson(a: JSONArray) = TrackerVisit(
    firstMs = a.getLong(0),
    lastMs = a.getLong(1),
    count = a.getInt(2),
    rssi = if (a.isNull(3)) null else a.getInt(3),
    where = if (a.length() > 4) GeoPoint(a.getDouble(4), a.getDouble(5)) else null,
    accuracyM = if (a.isNull(6)) null else a.getInt(6),
    fixAgeMs = a.optLong(7)
)

internal fun trackerHistoryEntryFromJson(o: JSONObject): TrackerHistoryEntry {
    val pl = o.optJSONArray("places") ?: JSONArray()
    val places = (0 until pl.length()).map { j ->
        val p = pl.getJSONArray(j)
        GeoPoint(p.getDouble(0), p.getDouble(1))
    }
    val type = runCatching { TrackerType.valueOf(o.getString("type")) }.getOrDefault(TrackerType.UNKNOWN_TRACKER)
    return TrackerHistoryEntry(
        o.getString("address"), type, o.getLong("first"), o.getLong("last"),
        o.getInt("count"), places, o.optBoolean("flagged"),
        o.optJSONArray("visits")?.let { v -> List(v.length()) { trackerVisitFromJson(v.getJSONArray(it)) } }.orEmpty()
    )
}

/**
 * Trackers detected so far, kept on this phone only (never uploaded). Many trackers change address, so
 * past [maxEntries] the ones seen longest ago make room, those that seemed to follow you last.
 */
class TrackerHistoryStore(
    context: Context,
    private val maxEntries: Int = 1_000,
    private val maxVisits: Int = 10_000
) {
    /** Writes to a new file and swaps it in, so a crash or full disk can't leave half a history behind. */
    private val file = AtomicFile(File(context.filesDir, "tracker_history.json"))
    private val entries = LinkedHashMap<String, TrackerHistoryEntry>()
    private var dirty = false
    private var lastSave = 0L

    private val _history = MutableStateFlow<List<TrackerHistoryEntry>>(emptyList())
    val history: StateFlow<List<TrackerHistoryEntry>> = _history

    init {
        load()
    }

    @Synchronized
    fun record(
        address: String, type: TrackerType, nowMs: Long, where: GeoPoint?, flagged: Boolean,
        rssi: Int? = null, accuracyM: Int? = null, fixAgeMs: Long = 0
    ) {
        val e = entries[address]
        val nowFlagged = flagged || (e?.flagged ?: false)
        val visit = TrackerVisit(nowMs, nowMs, 1, rssi, where, accuracyM.takeIf { where != null }, if (where != null) fixAgeMs else 0)
        val visits = e?.visits.orEmpty().withVisit(visit)
        val places = e?.places.orEmpty().withPlace(where)
        entries[address] = TrackerHistoryEntry(
            address = address,
            type = type,
            firstSeenMs = e?.firstSeenMs ?: nowMs,
            lastSeenMs = nowMs,
            timesSeen = (e?.timesSeen ?: 0) + 1,
            places = places,
            flagged = nowFlagged,
            visits = visits.latest(nowFlagged)
        )
        if (visits.size > (e?.visits?.size ?: 0)) makeRoomForVisits()
        if (entries.size > maxEntries) {
            entries.values.filter { it.address != address }.minWithOrNull(FIRST_TO_GO)?.let { entries.remove(it.address) }
        }
        dirty = true
        publish()
        if (nowMs - lastSave > 30_000) save()
    }

    /** Makes the last visit longer, or starts a new one after a gap or a move. */
    private fun List<TrackerVisit>.withVisit(now: TrackerVisit): List<TrackerVisit> {
        val last = lastOrNull() ?: return listOf(now)
        val here = last.where
        val samePlace = if (here == null || now.where == null) here == now.where
        else TrackerDetectorEngine.distanceMeters(here, now.where) < 400.0
        // Also when the phone's clock was set back: a visit can't end before it starts.
        if (!samePlace || now.firstMs - last.lastMs !in 0..VISIT_GAP_MS) return this + now
        val best = if (now.where != null && now.fixAgeMs < last.fixAgeMs) now else last // the freshest position
        return dropLast(1) + last.copy(
            lastMs = now.lastMs, count = last.count + 1,
            rssi = listOfNotNull(last.rssi, now.rssi).maxOrNull(),
            where = best.where, accuracyM = best.accuracyM, fixAgeMs = best.fixAgeMs
        )
    }

    private fun List<TrackerVisit>.latest(flagged: Boolean) = takeLast(if (flagged) MAX_VISITS_FLAGGED else MAX_VISITS)

    /** Keeps the file (and a backup of it) small: trackers that matter least lose their visits first. */
    private fun makeRoomForVisits() {
        var extra = entries.values.sumOf { it.visits.size } - maxVisits
        if (extra <= 0) return
        for (e in entries.values.filter { it.visits.isNotEmpty() }.sortedWith(FIRST_TO_GO)) {
            entries[e.address] = e.copy(visits = e.visits.drop(extra))
            extra -= e.visits.size
            if (extra <= 0) return
        }
    }

    /** Adds [where], unless it's near a place already in the list. Keeps the latest 20. */
    private fun List<GeoPoint>.withPlace(where: GeoPoint?): List<GeoPoint> =
        if (where == null || any { TrackerDetectorEngine.distanceMeters(it, where) < 400.0 }) this
        else (this + where).takeLast(20)

    /**
     * Adds a backup's trackers to the ones here. Restoring the same backup twice changes nothing more.
     * Past [maxEntries] the backup's make room, not the ones already here. False if the phone couldn't save it.
     */
    @Synchronized
    fun restore(backup: List<TrackerHistoryEntry>): Boolean {
        for (b in backup.sortedWith(FIRST_TO_GO.reversed())) {
            val e = entries[b.address]
            if (e == null) {
                if (entries.size < maxEntries) entries[b.address] = b.copy(visits = b.visits.latest(b.flagged))
                continue
            }
            entries[b.address] = TrackerHistoryEntry(
                address = b.address,
                type = if (b.lastSeenMs > e.lastSeenMs) b.type else e.type,
                firstSeenMs = minOf(b.firstSeenMs, e.firstSeenMs),
                lastSeenMs = maxOf(b.lastSeenMs, e.lastSeenMs),
                timesSeen = maxOf(b.timesSeen, e.timesSeen),
                places = b.places.fold(e.places) { all, p -> if (all.size < 20) all.withPlace(p) else all },
                flagged = b.flagged || e.flagged,
                visits = (e.visits + b.visits).groupBy { it.firstMs }.map { (_, same) -> same.maxBy { it.lastMs } }
                    .sortedBy { it.firstMs }.latest(b.flagged || e.flagged)
            )
        }
        makeRoomForVisits()
        dirty = true
        publish()
        save()
        return !dirty
    }

    @Synchronized
    fun clear() {
        entries.clear()
        dirty = true
        publish()
        save()
    }

    @Synchronized
    fun save() {
        if (!dirty) return
        runCatching {
            val arr = JSONArray()
            entries.values.forEach { arr.put(it.toJson()) }
            val out = file.startWrite()
            try {
                out.write(arr.toString().toByteArray(Charsets.UTF_8))
                file.finishWrite(out)
            } catch (e: IOException) {
                file.failWrite(out)
                throw e
            }
            dirty = false
        }.onFailure { Log.w(TAG, "Couldn't save the tracker history", it) }
        lastSave = System.currentTimeMillis() // after a failure too, so a full disk isn't retried on every packet
    }

    private fun load() {
        val arr = try {
            JSONArray(String(file.readFully(), Charsets.UTF_8))
        } catch (_: FileNotFoundException) {
            return // nothing saved yet
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read the tracker history", e)
            return
        }
        for (i in 0 until arr.length()) {
            // One entry that can't be read mustn't cost the rest.
            runCatching {
                val e = trackerHistoryEntryFromJson(arr.getJSONObject(i))
                entries[e.address] = e
            }
        }
        publish()
    }

    private fun publish() {
        _history.value = entries.values.sortedByDescending { it.lastSeenMs }
    }

    companion object {
        const val VISIT_GAP_MS = 15 * 60_000L
        internal const val MAX_VISITS_FLAGGED = 300
        private const val MAX_VISITS = 30
        private const val TAG = "TrackerHistoryStore"

        /** Which entries make room first: seen longest ago, and those that seemed to follow you last. */
        private val FIRST_TO_GO = compareBy<TrackerHistoryEntry> { it.flagged }.thenBy { it.lastSeenMs }
    }
}
