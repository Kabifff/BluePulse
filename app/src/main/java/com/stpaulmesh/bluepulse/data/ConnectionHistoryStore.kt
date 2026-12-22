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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One link-up or link-down event of a Bluetooth device, with where the phone was at the time. */
data class ConnectionEvent(
    val address: String,
    val name: String?,
    val connected: Boolean,
    val timeMs: Long,
    val lat: Double? = null,
    val lon: Double? = null
)

/** Per device: when it was last connected, when the link last dropped, and where. */
data class ConnectionSummary(
    val address: String,
    val name: String?,
    val lastConnectedMs: Long?,
    val lastDisconnectedMs: Long?,
    val lastDisconnectLat: Double?,
    val lastDisconnectLon: Double?,
    val connectedNow: Boolean,
    val totalConnections: Int,
    /** Sum of completed connection durations, in ms. */
    val totalConnectedMs: Long
)

/**
 * Remembers every Bluetooth connect / disconnect the system reports (even with Blue Pulse closed),
 * so the user can see when and where their earbuds, car or watch last dropped off.
 */
class ConnectionHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("bluepulse_connections", Context.MODE_PRIVATE)
    private val _events = MutableStateFlow(load())
    val events: StateFlow<List<ConnectionEvent>> = _events

    @Synchronized
    fun record(event: ConnectionEvent) {
        val list = (listOf(event) + _events.value).take(MAX_EVENTS)
        save(list)
    }

    @Synchronized
    fun clear() = save(emptyList())

    private fun save(list: List<ConnectionEvent>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().apply {
                put("a", e.address)
                e.name?.let { put("n", it) }
                put("c", e.connected)
                put("t", e.timeMs)
                e.lat?.let { put("lat", it) }
                e.lon?.let { put("lon", it) }
            })
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
        _events.value = list
    }

    private fun load(): List<ConnectionEvent> = runCatching {
        val arr = JSONArray(prefs.getString(KEY, "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ConnectionEvent(
                address = o.getString("a"),
                name = o.optString("n").takeIf { it.isNotEmpty() },
                connected = o.getBoolean("c"),
                timeMs = o.getLong("t"),
                lat = if (o.has("lat")) o.getDouble("lat") else null,
                lon = if (o.has("lon")) o.getDouble("lon") else null
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        private const val KEY = "events"
        const val MAX_EVENTS = 500

        /** Folds a newest-first event list into one summary per device, most recently active first. */
        fun summarize(eventsNewestFirst: List<ConnectionEvent>): List<ConnectionSummary> =
            eventsNewestFirst.groupBy { it.address }.map { (address, evs) ->
                val chronological = evs.sortedBy { it.timeMs }
                var openSince: Long? = null
                var total = 0L
                var count = 0
                chronological.forEach { e ->
                    if (e.connected) {
                        if (openSince == null) count++
                        openSince = openSince ?: e.timeMs
                    } else {
                        openSince?.let { total += (e.timeMs - it).coerceAtLeast(0) }
                        openSince = null
                    }
                }
                val lastDown = evs.firstOrNull { !it.connected }
                ConnectionSummary(
                    address = address,
                    name = evs.firstNotNullOfOrNull { it.name },
                    lastConnectedMs = evs.firstOrNull { it.connected }?.timeMs,
                    lastDisconnectedMs = lastDown?.timeMs,
                    lastDisconnectLat = lastDown?.lat,
                    lastDisconnectLon = lastDown?.lon,
                    connectedNow = evs.first().connected,
                    totalConnections = count,
                    totalConnectedMs = total
                )
            }.sortedByDescending { s -> maxOf(s.lastConnectedMs ?: 0, s.lastDisconnectedMs ?: 0) }
    }
}
