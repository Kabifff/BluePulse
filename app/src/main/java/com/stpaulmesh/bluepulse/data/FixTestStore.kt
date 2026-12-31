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
import com.stpaulmesh.bluepulse.domain.FixReading
import com.stpaulmesh.bluepulse.domain.HeardDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class FixTest(val before: FixReading? = null, val after: FixReading? = null)

/**
 * The before/after test in progress. It's saved because the change being tested can take a while, like
 * restarting a router, and Android may close the app meanwhile.
 */
class FixTestStore(context: Context) {
    private val prefs = context.getSharedPreferences("bluepulse_fix_test", Context.MODE_PRIVATE)
    private val _test = MutableStateFlow(FixTest(load(BEFORE), load(AFTER)))
    val test: StateFlow<FixTest> = _test

    @Synchronized
    fun save(test: FixTest) {
        prefs.edit()
            .putString(BEFORE, test.before?.toJson()?.toString())
            .putString(AFTER, test.after?.toJson()?.toString())
            .apply()
        _test.value = test
    }

    private fun load(key: String): FixReading? =
        runCatching { prefs.getString(key, null)?.let { fixReadingFromJson(JSONObject(it)) } }.getOrNull()

    private companion object {
        const val BEFORE = "before"
        const val AFTER = "after"
    }
}

internal fun FixReading.toJson(): JSONObject = JSONObject()
    .put("time", timeMs)
    .put("blocks", JSONArray(blockSeconds))
    .put("wifi", JSONArray(wifi))
    .put("devices", JSONObject(devices.mapValues { (_, d) -> JSONObject().put("packets", JSONArray(d.packets)).put("rssi", d.meanRssi) }))

internal fun fixReadingFromJson(o: JSONObject): FixReading {
    val blocks = o.getJSONArray("blocks").let { a -> List(a.length()) { a.getDouble(it) } }
    val devices = o.getJSONObject("devices")
    return FixReading(
        timeMs = o.getLong("time"),
        blockSeconds = blocks,
        devices = devices.keys().asSequence().associateWith { address ->
            val d = devices.getJSONObject(address)
            val packets = d.getJSONArray("packets").let { a -> List(a.length()) { a.getInt(it) } }
            require(packets.size == blocks.size)
            HeardDevice(packets, d.getDouble("rssi"))
        },
        wifi = o.getJSONArray("wifi").let { a -> List(a.length()) { a.getString(it) } }
    )
}
