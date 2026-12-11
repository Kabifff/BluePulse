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
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.TrackerDetectorEngine
import com.stpaulmesh.bluepulse.domain.TrackerType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class TrackerHistoryEntry(
    val address: String,
    val type: TrackerType,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val timesSeen: Int,
    val places: List<GeoPoint>,
    val flagged: Boolean
)

/** Every tracker ever detected, kept on this phone only (never uploaded). */
class TrackerHistoryStore(context: Context) {
    private val file = File(context.filesDir, "tracker_history.json")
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
        val places = (e?.places ?: emptyList()).toMutableList()
        if (where != null && places.none { TrackerDetectorEngine.distanceMeters(it, where) < 400.0 }) {
            places.add(where)
            if (places.size > 20) places.removeAt(0)
        }
        entries[address] = TrackerHistoryEntry(
            address = address,
            type = type,
            firstSeenMs = e?.firstSeenMs ?: nowMs,
            lastSeenMs = nowMs,
            timesSeen = (e?.timesSeen ?: 0) + 1,
            places = places,
            flagged = flagged || (e?.flagged ?: false)
        )
        dirty = true
        publish()
        if (nowMs - lastSave > 30_000) save()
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
            entries.values.forEach { e ->
                arr.put(JSONObject().apply {
                    put("address", e.address)
                    put("type", e.type.name)
                    put("first", e.firstSeenMs)
                    put("last", e.lastSeenMs)
                    put("count", e.timesSeen)
                    put("flagged", e.flagged)
                    put("places", JSONArray().apply {
                        e.places.forEach { p -> put(JSONArray().put(p.lat).put(p.lon)) }
                    })
                })
            }
            file.writeText(arr.toString())
            dirty = false
            lastSave = System.currentTimeMillis()
        }
    }

    private fun load() {
        runCatching {
            if (!file.exists()) return
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pl = o.optJSONArray("places") ?: JSONArray()
                val places = (0 until pl.length()).map { j ->
                    val p = pl.getJSONArray(j)
                    GeoPoint(p.getDouble(0), p.getDouble(1))
                }
                val type = runCatching { TrackerType.valueOf(o.getString("type")) }.getOrDefault(TrackerType.UNKNOWN_TRACKER)
                entries[o.getString("address")] = TrackerHistoryEntry(
                    o.getString("address"), type, o.getLong("first"), o.getLong("last"),
                    o.getInt("count"), places, o.optBoolean("flagged")
                )
            }
        }
        publish()
    }

    private fun publish() {
        _history.value = entries.values.sortedByDescending { it.lastSeenMs }
    }
}
