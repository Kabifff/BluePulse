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
import com.stpaulmesh.bluepulse.domain.FoundTag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

internal fun FoundTag.toJson(): JSONObject = JSONObject().apply {
    put("url", url)
    put("time", timeMs)
    lat?.let { put("lat", it) }
    lon?.let { put("lon", it) }
    if (note.isNotEmpty()) put("note", note)
}

internal fun foundTagFromJson(o: JSONObject) = FoundTag(
    url = o.getString("url"),
    timeMs = o.getLong("time"),
    lat = if (o.has("lat")) o.getDouble("lat") else null,
    lon = if (o.has("lon")) o.getDouble("lon") else null,
    note = o.optString("note")
)

/** Trackers read by NFC tap: their link, when and where, and a note (the serial number). Kept on the phone. */
class FoundTagStore(context: Context) {
    private val prefs = context.getSharedPreferences("bluepulse_found_tags", Context.MODE_PRIVATE)
    private val _tags = MutableStateFlow(load())
    /** Newest first. */
    val tags: StateFlow<List<FoundTag>> = _tags

    /**
     * Saves a tap. Holding the phone on a tag can read it several times, so the same link within
     * a minute counts once. Returns false for such a repeat.
     */
    @Synchronized
    fun add(tag: FoundTag): Boolean {
        val latest = _tags.value.firstOrNull { it.url == tag.url }
        if (latest != null && tag.timeMs - latest.timeMs < 60_000) return false
        save(listOf(tag) + _tags.value.take(MAX - 1))
        return true
    }

    @Synchronized
    fun setNote(timeMs: Long, note: String) =
        save(_tags.value.map { if (it.timeMs == timeMs) it.copy(note = note.trim().take(120)) else it })

    @Synchronized
    fun remove(timeMs: Long) = save(_tags.value.filterNot { it.timeMs == timeMs })

    /**
     * Adds a backup's tags to the ones here, which are all kept. Tags are told apart by their time.
     * False if the phone couldn't save them.
     */
    @Synchronized
    fun restore(tags: List<FoundTag>): Boolean {
        val notes = tags.associate { it.timeMs to it.note }
        val here = _tags.value.map { if (it.note.isEmpty()) it.copy(note = notes[it.timeMs].orEmpty()) else it }
        val merged = (here + tags.sortedByDescending { it.timeMs }).distinctBy { it.timeMs }.take(MAX).sortedByDescending { it.timeMs }
        _tags.value = merged
        return prefs.edit().putString(KEY, json(merged)).commit()
    }

    private fun json(list: List<FoundTag>) = JSONArray(list.map { it.toJson() }).toString()

    private fun save(list: List<FoundTag>) {
        prefs.edit().putString(KEY, json(list)).apply()
        _tags.value = list
    }

    private fun load(): List<FoundTag> = runCatching {
        val arr = JSONArray(prefs.getString(KEY, "[]")!!)
        (0 until arr.length()).map { foundTagFromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private companion object {
        const val KEY = "found_tags_json"
        const val MAX = 100
    }
}
