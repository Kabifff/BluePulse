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

data class TrackerHistoryEntry(
    val address: String,
    val type: TrackerType,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val timesSeen: Int,
    val places: List<GeoPoint>,
    val flagged: Boolean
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
}

internal fun trackerHistoryEntryFromJson(o: JSONObject): TrackerHistoryEntry {
    val pl = o.optJSONArray("places") ?: JSONArray()
    val places = (0 until pl.length()).map { j ->
        val p = pl.getJSONArray(j)
        GeoPoint(p.getDouble(0), p.getDouble(1))
    }
    val type = runCatching { TrackerType.valueOf(o.getString("type")) }.getOrDefault(TrackerType.UNKNOWN_TRACKER)
    return TrackerHistoryEntry(
        o.getString("address"), type, o.getLong("first"), o.getLong("last"),
        o.getInt("count"), places, o.optBoolean("flagged")
    )
}

/**
 * Trackers detected so far, kept on this phone only (never uploaded). Many trackers change address, so
 * past [maxEntries] the ones seen longest ago make room, those that seemed to follow you last.
 */
class TrackerHistoryStore(context: Context, private val maxEntries: Int = 1_000) {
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
    fun record(address: String, type: TrackerType, nowMs: Long, where: GeoPoint?, flagged: Boolean) {
        val e = entries[address]
        val places = e?.places.orEmpty().withPlace(where)
        entries[address] = TrackerHistoryEntry(
            address = address,
            type = type,
            firstSeenMs = e?.firstSeenMs ?: nowMs,
            lastSeenMs = nowMs,
            timesSeen = (e?.timesSeen ?: 0) + 1,
            places = places,
            flagged = flagged || (e?.flagged ?: false)
        )
        if (entries.size > maxEntries) {
            entries.values.filter { it.address != address }.minWithOrNull(FIRST_TO_GO)?.let { entries.remove(it.address) }
        }
        dirty = true
        publish()
        if (nowMs - lastSave > 30_000) save()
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
                if (entries.size < maxEntries) entries[b.address] = b
                continue
            }
            entries[b.address] = TrackerHistoryEntry(
                address = b.address,
                type = if (b.lastSeenMs > e.lastSeenMs) b.type else e.type,
                firstSeenMs = minOf(b.firstSeenMs, e.firstSeenMs),
                lastSeenMs = maxOf(b.lastSeenMs, e.lastSeenMs),
                timesSeen = maxOf(b.timesSeen, e.timesSeen),
                places = b.places.fold(e.places) { all, p -> if (all.size < 20) all.withPlace(p) else all },
                flagged = b.flagged || e.flagged
            )
        }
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

    private companion object {
        const val TAG = "TrackerHistoryStore"

        /** Which entries make room first: seen longest ago, and those that seemed to follow you last. */
        val FIRST_TO_GO = compareBy<TrackerHistoryEntry> { it.flagged }.thenBy { it.lastSeenMs }
    }
}
