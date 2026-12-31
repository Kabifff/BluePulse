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
import android.util.Log
import com.stpaulmesh.bluepulse.domain.NoiseHour
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Executors

/**
 * How busy the air was, hour by hour, for the last [KEEP_DAYS] days. It holds only counts: no names,
 * addresses or places. Written once a minute while the monitor runs, and when it stops.
 */
class NoiseHistoryStore(context: Context) {
    private val file = File(context.filesDir, "noise_history.json")
    private val historyFile = HistoryFile(file)
    private val writer = Executors.newSingleThreadExecutor()
    private val slots = LinkedHashMap<Pair<Long, Int>, NoiseHour>()
    private var savedMs = 0L
    private var lastSecond = 0L
    private var dirty = false
    private val _hours = MutableStateFlow(load())
    /** Every measured hour, oldest first. Refreshed when it's saved. */
    val hours: StateFlow<List<NoiseHour>> = _hours

    init {
        _hours.value.forEach { slots[it.epochDay to it.hour] = it }
    }

    /** One second of listening with [devices] in earshot. Asking again within the same second adds nothing. */
    @Synchronized
    fun second(nowMs: Long, devices: Int, zone: ZoneId = ZoneId.systemDefault()) {
        if (nowMs / 1000 == lastSecond) return
        lastSecond = nowMs / 1000
        change(nowMs, zone) { it.copy(seconds = it.seconds + 1, deviceSeconds = it.deviceSeconds + devices) }
        if (nowMs - savedMs !in 0 until SAVE_EVERY_MS) save(nowMs)
    }

    /** Reception dropped at [startMs] and came back. */
    @Synchronized
    fun drop(startMs: Long, zone: ZoneId = ZoneId.systemDefault()) = change(startMs, zone) { it.copy(drops = it.drops + 1) }

    private fun change(timeMs: Long, zone: ZoneId, update: (NoiseHour) -> NoiseHour) {
        val local = Instant.ofEpochMilli(timeMs).atZone(zone)
        val key = local.toLocalDate().toEpochDay() to local.hour
        slots[key] = update(slots[key] ?: NoiseHour(key.first, key.second, 0, 0))
        dirty = true
    }

    @Synchronized
    fun flush(nowMs: Long = System.currentTimeMillis()) {
        if (dirty) save(nowMs)
    }

    @Synchronized
    fun clear() {
        slots.clear()
        dirty = false
        _hours.value = emptyList()
        writer.execute { runCatching { historyFile.clear() }.onFailure { Log.w(TAG, "Couldn't remove the interference history", it) } }
    }

    private fun save(nowMs: Long) {
        savedMs = nowMs
        dirty = false
        // Counted from today, not from the newest hour: that one could carry a wrong date.
        val today = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        slots.keys.removeIf { it.first <= today - KEEP_DAYS }
        val list = slots.values.sortedWith(compareBy({ it.epochDay }, { it.hour }))
        _hours.value = list
        writer.execute {
            if (list !== _hours.value) return@execute // cleared, or a newer save is waiting
            runCatching {
                val arr = JSONArray()
                list.forEach { arr.put(JSONArray().put(it.epochDay).put(it.hour).put(it.seconds).put(it.deviceSeconds).put(it.drops)) }
                historyFile.save(arr.toString())
            }.onFailure { Log.w(TAG, "Couldn't save the interference history", it) }
        }
    }

    private fun load(): List<NoiseHour> = runCatching {
        val arr = JSONArray(file.readText())
        (0 until arr.length()).map { i ->
            val a = arr.getJSONArray(i)
            NoiseHour(a.getLong(0), a.getInt(1), a.getInt(2), a.getLong(3), a.getInt(4))
        }.filter { it.hour in 0..23 && it.seconds >= 0 && it.deviceSeconds >= 0 && it.drops >= 0 }
    }.getOrDefault(emptyList())

    companion object {
        const val KEEP_DAYS = 56L
        private const val SAVE_EVERY_MS = 60_000L
        private const val TAG = "NoiseHistoryStore"
    }
}
