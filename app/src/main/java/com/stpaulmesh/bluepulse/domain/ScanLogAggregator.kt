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

import org.json.JSONObject

/** One device during one minute: how often it was heard and how strong. */
data class ScanLogEntry(
    val minuteMs: Long,
    val address: String,
    val name: String?,
    val count: Int,
    val minRssi: Int,
    val maxRssi: Int,
    val avgRssi: Int
) {
    fun toJson(): JSONObject = JSONObject()
        .put("t", minuteMs).put("a", address).apply { name?.let { put("n", it) } }
        .put("c", count).put("min", minRssi).put("max", maxRssi).put("avg", avgRssi)

    companion object {
        fun fromJson(o: JSONObject) = ScanLogEntry(
            o.getLong("t"), o.getString("a"), o.optString("n").ifEmpty { null },
            o.getInt("c"), o.getInt("min"), o.getInt("max"), o.getInt("avg")
        )
    }
}

/** Per device: what the log holds about it. */
data class ScanLogDevice(
    val address: String,
    val name: String?,
    val minutes: Int,
    val firstMs: Long,
    val lastMs: Long,
    val avgRssi: Int,
    val bestRssi: Int
)

/**
 * Folds every advertisement heard into one [ScanLogEntry] per device per minute, so a day of
 * scanning stays small. Not thread-safe; callers lock.
 */
class ScanLogAggregator {
    private class Bucket(var name: String?, var count: Int = 0, var min: Int = Int.MAX_VALUE, var max: Int = Int.MIN_VALUE, var sum: Long = 0)

    private val buckets = HashMap<Pair<Long, String>, Bucket>()

    fun add(address: String, name: String?, rssi: Int, timeMs: Long) {
        val b = buckets.getOrPut(minuteOf(timeMs) to address) { Bucket(name) }
        if (name != null) b.name = name
        b.count++
        b.min = minOf(b.min, rssi)
        b.max = maxOf(b.max, rssi)
        b.sum += rssi
    }

    /** Removes and returns the minutes that ended before [nowMs] (all of them with [all]). */
    fun drain(nowMs: Long, all: Boolean = false): List<ScanLogEntry> {
        val current = minuteOf(nowMs)
        val done = buckets.filterKeys { all || it.first < current }
        done.keys.forEach { buckets.remove(it) }
        return done.map { (k, b) ->
            ScanLogEntry(k.first, k.second, b.name, b.count, b.min, b.max, Math.round(b.sum.toDouble() / b.count).toInt())
        }.sortedWith(compareBy({ it.minuteMs }, { it.address }))
    }

    companion object {
        fun minuteOf(timeMs: Long) = timeMs - Math.floorMod(timeMs, 60_000L)

        /** Per-device totals over [entries]. */
        fun devices(entries: Sequence<ScanLogEntry>): List<ScanLogDevice> {
            class Acc(var name: String?, var minutes: Int, var first: Long, var last: Long, var sum: Long, var n: Long, var best: Int)
            val m = LinkedHashMap<String, Acc>()
            entries.forEach { e ->
                val a = m.getOrPut(e.address) { Acc(e.name, 0, e.minuteMs, e.minuteMs, 0, 0, e.maxRssi) }
                if (e.name != null) a.name = e.name
                a.minutes++
                a.first = minOf(a.first, e.minuteMs)
                a.last = maxOf(a.last, e.minuteMs)
                a.sum += e.avgRssi.toLong() * e.count
                a.n += e.count
                a.best = maxOf(a.best, e.maxRssi)
            }
            return m.map { (addr, a) ->
                ScanLogDevice(addr, a.name, a.minutes, a.first, a.last, Math.round(a.sum.toDouble() / a.n).toInt(), a.best)
            }.sortedByDescending { it.minutes }
        }
    }
}
