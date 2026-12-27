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
import com.stpaulmesh.bluepulse.domain.ScanLogAggregator
import com.stpaulmesh.bluepulse.domain.ScanLogDevice
import com.stpaulmesh.bluepulse.domain.ScanLogEntry
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Long-term scan log (off unless the user turns it on): every device heard, summarised per
 * minute, written to one file per day in the app's private storage and deleted after the
 * chosen number of days. Nothing leaves the phone unless the user exports it.
 */
object ScanLog {
    private var dir: File? = null
    private var settings: SettingsStore? = null
    private val aggregator = ScanLogAggregator()
    private val lock = Any()
    private var lastPruneMs = 0L
    /** The minute being collected; finished minutes are only looked for when it changes. */
    private var currentMinute = 0L

    fun init(context: Context, settingsStore: SettingsStore) {
        dir = File(context.filesDir, "scanlog").apply { mkdirs() }
        settings = settingsStore
    }

    val enabled: Boolean get() = settings?.scanLogEnabled?.value == true

    /** Called for every advertisement while scanning. Writes when a minute is complete. */
    fun record(address: String, name: String?, rssi: Int, timeMs: Long) {
        if (!enabled) return
        val done = synchronized(lock) {
            aggregator.add(address, name, rssi, timeMs)
            val minute = ScanLogAggregator.minuteOf(timeMs)
            if (minute == currentMinute) emptyList() else aggregator.drain(timeMs).also { currentMinute = minute }
        }
        if (done.isNotEmpty()) write(done, timeMs)
    }

    /** Writes the minute in progress too (when scanning stops). */
    fun flush(nowMs: Long = System.currentTimeMillis()) {
        val done = synchronized(lock) { aggregator.drain(nowMs, all = true) }
        if (done.isNotEmpty()) write(done, nowMs)
    }

    private fun write(entries: List<ScanLogEntry>, nowMs: Long) {
        val d = dir ?: return
        synchronized(this) {
            entries.groupBy { dayName(it.minuteMs) }.forEach { (day, list) ->
                runCatching { File(d, "$day.jsonl").appendText(list.joinToString("\n", postfix = "\n") { it.toJson().toString() }) }
                    .onFailure { Log.w("ScanLog", "Couldn't write to the scan log", it) }
            }
            if (nowMs - lastPruneMs > 60 * 60_000L) {
                lastPruneMs = nowMs
                prune(nowMs)
            }
        }
    }

    /** Deletes days older than the retention setting, and the oldest days past [MAX_BYTES]. */
    fun prune(nowMs: Long = System.currentTimeMillis()) {
        val d = dir ?: return
        val keepDays = settings?.scanLogDays?.value ?: 7
        val oldest = dayName(nowMs - keepDays * 24 * 60 * 60_000L)
        val files = dayFiles().toMutableList()
        files.filter { it.nameWithoutExtension < oldest }.forEach { it.delete(); files.remove(it) }
        var total = files.sumOf { it.length() }
        for (f in files) { // oldest first
            if (total <= MAX_BYTES) break
            total -= f.length()
            f.delete()
        }
        d.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    private fun dayFiles(): List<File> =
        dir?.listFiles { f -> f.name.endsWith(".jsonl") }?.sortedBy { it.name }.orEmpty()

    fun sizeBytes(): Long = dayFiles().sumOf { it.length() }

    /** Every stored entry, oldest first, read lazily. Optionally only one device's. */
    fun entries(address: String? = null): Sequence<ScanLogEntry> = dayFiles().asSequence().flatMap(::lines)
        .filter { address == null || "\"$address\"" in it }
        .mapNotNull { runCatching { ScanLogEntry.fromJson(JSONObject(it)) }.getOrNull() }
        .filter { address == null || it.address == address }

    /** One line at a time: a day can be tens of megabytes. */
    private fun lines(f: File): Sequence<String> = sequence {
        try {
            f.bufferedReader().use { r ->
                while (true) yield(r.readLine() ?: break)
            }
        } catch (e: IOException) {
            Log.w("ScanLog", "Couldn't read ${f.name}", e) // deleted meanwhile, or damaged: go on with the next day
        }
    }

    fun devices(): List<ScanLogDevice> = ScanLogAggregator.devices(entries())

    fun clear() {
        synchronized(lock) { aggregator.drain(0, all = true) }
        synchronized(this) { dayFiles().forEach { it.delete() } }
    }

    /** Writes the log (or one device's) as a single JSON file for sharing. */
    fun export(cacheDir: File, address: String? = null): File? = runCatching {
        flush()
        val out = File(File(cacheDir, "shared").apply { mkdirs() }, "bluepulse-scan-log-${dayName(System.currentTimeMillis())}.json")
        out.bufferedWriter().use { writeJson(it, entries(address), System.currentTimeMillis()) }
        out
    }.onFailure { Log.w("ScanLog", "Export failed", it) }.getOrNull()

    /** Writes entry by entry, because the whole log at once doesn't fit in memory. */
    internal fun writeJson(out: Writer, entries: Sequence<ScanLogEntry>, exportedMs: Long) {
        val about = "One entry per device per minute. t = minute start (ms since 1970, UTC), a = address, " +
            "n = name, c = advertisements heard, min/max/avg = signal in dBm."
        out.write("{\n \"app\": \"Blue Pulse\",\n \"format\": ${JSONObject.quote(about)},\n \"exportedMs\": $exportedMs,\n \"entries\": [")
        entries.forEachIndexed { i, e ->
            out.write(if (i == 0) "\n  " else ",\n  ")
            out.write(e.toJson().toString())
        }
        out.write("\n ]\n}\n")
    }

    private fun dayName(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))

    /** Stop writing well before the phone runs short of space. */
    private const val MAX_BYTES = 200L * 1024 * 1024
}
