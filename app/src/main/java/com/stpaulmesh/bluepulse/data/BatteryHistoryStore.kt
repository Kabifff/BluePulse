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
import com.stpaulmesh.bluepulse.domain.BatteryReading
import com.stpaulmesh.bluepulse.domain.BatteryStats
import com.stpaulmesh.bluepulse.domain.EarbudsReading
import com.stpaulmesh.bluepulse.service.AlertNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Battery readings of your Bluetooth devices over time: headphones, watches, keyboards, and each
 * AirPod and its case. Kept on the phone for [KEEP_DAYS] days. Warns once when a device drops
 * below the low-battery level.
 */
class BatteryHistoryStore(private val context: Context, private val settings: SettingsStore) {
    private val file = File(context.filesDir, "battery_history.json")
    private val historyFile = HistoryFile(file)
    private val writer = Executors.newSingleThreadExecutor()
    private val _readings = MutableStateFlow(load())
    /** Every stored reading, oldest first. */
    val readings: StateFlow<List<BatteryReading>> = _readings

    @Synchronized
    fun record(r: BatteryReading) {
        if (r.percent !in 0..100) return
        val list = _readings.value
        val previous = list.lastOrNull { it.key == r.key }
        if (!BatteryStats.worthStoring(previous, r)) return
        if (settings.lowBatteryAlert.value && BatteryStats.crossedBelow(previous, r, settings.lowBatteryPercent.value)) {
            AlertNotifier.lowBattery(context, r.label, r.percent)
        }
        val cutoff = r.timeMs - KEEP_DAYS * 24 * 60 * 60_000L
        save((list.filter { it.timeMs >= cutoff } + r).takeLast(MAX_READINGS))
    }

    /** A paired device's own battery report (headsets, watches, keyboards…). */
    fun recordDevice(address: String, name: String?, percent: Int?, timeMs: Long = System.currentTimeMillis()) {
        if (percent == null) return
        record(BatteryReading(address, name ?: address, timeMs, percent))
    }

    /** Each part of a pair of AirPods / Beats that reported a level. */
    fun recordEarbuds(r: EarbudsReading) {
        val name = r.model
        if (r.isHeadphones) {
            (r.left ?: r.right)?.let { record(BatteryReading("earbuds:$name", name, r.timeMs, it, r.leftCharging || r.rightCharging)) }
            return
        }
        r.left?.let { record(BatteryReading("earbuds:$name:L", "$name (left)", r.timeMs, it, r.leftCharging)) }
        r.right?.let { record(BatteryReading("earbuds:$name:R", "$name (right)", r.timeMs, it, r.rightCharging)) }
        r.case?.let { record(BatteryReading("earbuds:$name:case", "$name (case)", r.timeMs, it, r.caseCharging)) }
    }

    @Synchronized
    fun forget(key: String) = save(_readings.value.filter { it.key != key }, removing = true)

    @Synchronized
    fun clear() = save(emptyList(), removing = true)

    private fun save(list: List<BatteryReading>, removing: Boolean = false) {
        _readings.value = list
        // Off the caller's thread (often the main one); one writer keeps the saves in order.
        writer.execute {
            if (!removing && list !== _readings.value) return@execute // a newer save is already waiting
            runCatching {
                if (list.isEmpty()) return@runCatching historyFile.clear()
                val arr = JSONArray()
                list.forEach {
                    arr.put(JSONObject().put("k", it.key).put("l", it.label).put("t", it.timeMs).put("p", it.percent).put("c", it.charging))
                }
                historyFile.save(arr.toString())
            }.onFailure {
                Log.w("BatteryHistoryStore", "Couldn't save the battery history", it)
                if (removing) {
                    val persisted = load()
                    synchronized(this@BatteryHistoryStore) {
                        if (_readings.value === list) _readings.value = persisted
                    }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        android.widget.Toast.makeText(context, "Could not remove battery history. Try again.",
                            android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun load(): List<BatteryReading> = runCatching {
        val arr = JSONArray(file.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            BatteryReading(o.getString("k"), o.getString("l"), o.getLong("t"), o.getInt("p"), o.optBoolean("c"))
        }
    }.getOrDefault(emptyList())

    companion object {
        const val KEEP_DAYS = 30
        private const val MAX_READINGS = 6_000
    }
}
