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

import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.SafePlace
import com.stpaulmesh.bluepulse.domain.TrackerBattery
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.hid.KeyboardLayout
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** What a backup file holds. [settings] are the plain settings, by the name they're saved under. */
data class BackupData(
    val settings: Map<String, Any> = emptyMap(),
    val favorites: Map<String, Favorite> = emptyMap(),
    val trusted: Set<String> = emptySet(),
    val safePlaces: List<SafePlace> = emptyList(),
    val macros: List<Macro> = emptyList(),
    val audioRules: Map<String, AudioRule> = emptyMap(),
    val trackerHistory: List<TrackerHistoryEntry> = emptyList(),
    val foundTags: List<FoundTag> = emptyList()
) {
    val isEmpty: Boolean get() = this == BackupData()
}

/** A backup file that passed every check. [skipped] counts the entries in it that didn't make sense. */
data class ReadBackup(val data: BackupData, val createdMs: Long, val skipped: Int)

/** Why a file can't be restored. [message] is for the user. */
class BackupException(override val message: String) : Exception(message)

/**
 * The backup file: one JSON object, with [VERSION] in it.
 *
 * Reading checks the whole file before anything on the phone changes. A file that isn't a backup, is
 * cut off, or comes from a newer format is refused. Within a good file, an entry with an impossible value
 * is skipped, names this version doesn't know are ignored, and a part that's missing (an older file)
 * leaves what's on the phone as it is.
 *
 * Raise [VERSION] only when a file can no longer be understood by older versions of the app.
 */
object BackupCodec {
    const val VERSION = 1
    const val MAX_BYTES = 8 * 1024 * 1024
    private const val FORMAT = "bluepulse-backup"

    private const val NOT_A_BACKUP = "That file isn't a Blue Pulse backup. Nothing was changed."
    private const val DAMAGED = "That backup is damaged or incomplete. Nothing was changed."
    private const val NEWER = "That backup is from a newer version of Blue Pulse. Update this app, then try again. Nothing was changed."
    private const val EMPTY = "There's nothing in that backup to restore. Nothing was changed."

    fun encode(data: BackupData, nowMs: Long): String = JSONObject().apply {
        put("format", FORMAT)
        put("version", VERSION)
        put("created", nowMs)
        put("settings", JSONObject(data.settings))
        put("favorites", JSONObject(data.favorites.mapValues { it.value.toJson() }))
        put("trusted", JSONArray(data.trusted))
        put("safePlaces", JSONArray(data.safePlaces.map { it.toJson() }))
        put("macros", JSONArray(data.macros.map { it.toJson() }))
        put("audioRules", JSONObject(data.audioRules.mapValues { it.value.toJson() }))
        put("trackerHistory", JSONArray(data.trackerHistory.map { it.toJson() }))
        put("foundTags", JSONArray(data.foundTags.map { it.toJson() }))
    }.toString()

    /** Reads a whole file, but never more than [MAX_BYTES] of it. */
    fun decode(input: InputStream): ReadBackup {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_BYTES) throw BackupException(NOT_A_BACKUP)
        }
        return decode(String(out.toByteArray(), Charsets.UTF_8))
    }

    fun decode(text: String): ReadBackup {
        val root = try {
            JSONObject(text.removePrefix("\uFEFF"))
        } catch (_: Exception) {
            throw BackupException(if (FORMAT in text) DAMAGED else NOT_A_BACKUP)
        } catch (_: StackOverflowError) { // brackets nested thousands deep
            throw BackupException(NOT_A_BACKUP)
        }
        if (root.opt("format") != FORMAT) throw BackupException(NOT_A_BACKUP)
        val version = root.opt("version") as? Int ?: throw BackupException(DAMAGED)
        if (version > VERSION) throw BackupException(NEWER)
        if (version < 1) throw BackupException(DAMAGED)

        val reader = Reader(root)
        val data = BackupData(
            settings = reader.map("settings", known = SETTINGS.keys) { key, v -> checkNotNull(SETTINGS.getValue(key)(v)) },
            favorites = reader.map("favorites") { _, v -> checked(favoriteFromJson(v as JSONObject)) }.byAddress(reader),
            trusted = reader.list("trusted") { address(it as String) }.toSet(),
            safePlaces = reader.list("safePlaces") { checked(safePlaceFromJson(it as JSONObject)) },
            macros = reader.list("macros") { macroFromJson(it as JSONObject) },
            audioRules = reader.map("audioRules") { _, v -> checked(audioRuleFromJson(v as JSONObject)) }.byAddress(reader),
            trackerHistory = reader.list("trackerHistory") { checked(trackerHistoryEntryFromJson(it as JSONObject)) },
            foundTags = reader.list("foundTags") { checked(foundTagFromJson(it as JSONObject)) }
        )
        if (data.isEmpty) throw BackupException(EMPTY)
        return ReadBackup(data, root.optLong("created"), reader.skipped)
    }

    /** Reads the parts of a file, counting the entries it has to leave out. */
    private class Reader(private val root: JSONObject) {
        var skipped = 0

        fun <T : Any> list(name: String, read: (Any) -> T): List<T> {
            if (!root.has(name)) return emptyList()
            val arr = root.optJSONArray(name) ?: throw BackupException(DAMAGED)
            return (0 until arr.length()).mapNotNull { i -> orSkip { read(arr.get(i)) } }
        }

        /** [known] limits which names are read; others, from a newer app, are passed over without counting. */
        fun <T : Any> map(name: String, known: Set<String>? = null, read: (String, Any) -> T): Map<String, T> {
            if (!root.has(name)) return emptyMap()
            val o = root.optJSONObject(name) ?: throw BackupException(DAMAGED)
            return buildMap {
                o.keys().asSequence().filter { known == null || it in known }.forEach { key ->
                    orSkip { read(key, o.get(key)) }?.let { put(key, it) }
                }
            }
        }

        fun <T : Any> orSkip(read: () -> T): T? = try {
            read()
        } catch (_: Exception) {
            skipped++
            null
        }
    }

    private fun <T : Any> Map<String, T>.byAddress(reader: Reader): Map<String, T> =
        entries.mapNotNull { (key, v) -> reader.orSkip { address(key) to v } }.toMap()

    // What counts as a sensible value. Each check throws on a bad one, and the entry is skipped.

    private val ADDRESS = Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}")
    private const val YEAR_2100_MS = 4_102_444_800_000L

    private fun address(s: String): String = s.trim().uppercase().also { require(ADDRESS.matches(it)) }
    private fun time(ms: Long) = require(ms in 0..YEAR_2100_MS)

    /** A place needs both numbers. (Written so that NaN fails too.) */
    private fun place(lat: Double?, lon: Double?) {
        if (lat == null && lon == null) return
        require(lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0)
    }

    private fun checked(f: Favorite): Favorite {
        time(f.lastSeenMs)
        place(f.lat, f.lon)
        // A kind or battery level this version doesn't know isn't worth losing the device over.
        return f.copy(
            trackerType = f.trackerType?.takeIf { t -> TrackerType.entries.any { it.name == t } },
            battery = TrackerBattery.fromName(f.battery)?.name
        )
    }

    private fun checked(p: SafePlace): SafePlace {
        place(p.lat, p.lon)
        require(p.radiusM in 10..10_000)
        return p
    }

    private fun checked(r: AudioRule): AudioRule {
        require(r.volumePercent == null || r.volumePercent in 0..100)
        return r
    }

    private fun checked(e: TrackerHistoryEntry): TrackerHistoryEntry {
        time(e.firstSeenMs)
        time(e.lastSeenMs)
        require(e.firstSeenMs <= e.lastSeenMs && e.timesSeen > 0 && e.places.size <= 20)
        e.places.forEach { p: GeoPoint -> place(p.lat, p.lon) }
        require(e.visits.size <= TrackerHistoryStore.MAX_VISITS_FLAGGED)
        e.visits.forEach { v ->
            time(v.firstMs)
            time(v.lastMs)
            place(v.where?.lat, v.where?.lon)
            require(v.firstMs <= v.lastMs && v.count > 0 && (v.accuracyM ?: 0) >= 0 && v.fixAgeMs >= 0)
        }
        return e.copy(address = address(e.address))
    }

    private fun checked(t: FoundTag): FoundTag {
        time(t.timeMs)
        place(t.lat, t.lon)
        require(t.url.isNotBlank())
        return t
    }

    private fun onOff(v: Any): Any? = v as? Boolean
    private fun number(allowed: Iterable<Int>): (Any) -> Any? = { v -> (v as? Int)?.takeIf { it in allowed } }

    /** Every setting a backup can hold, and which values are allowed. Null means a bad value. */
    internal val SETTINGS: Map<String, (Any) -> Any?> = mapOf(
        "theme_mode" to { v -> v.takeIf { ThemeMode.entries.any { it.name == v } } },
        "dynamic_color" to ::onOff,
        "auto_reconnect" to ::onOff,
        "alert_favorites" to ::onOff,
        "alert_new_devices" to ::onOff,
        "alert_left_behind" to ::onOff,
        "scan_log_enabled" to ::onOff,
        "scan_log_days" to number(listOf(1, 7, 30)),
        "hid_layout" to { v -> v.takeIf { v == "" || KeyboardLayout.entries.any { it.name == v } } },
        "auto_connect_order" to { v ->
            (v as? String)?.split(',')?.filter { it.isNotBlank() }?.joinToString(",") { address(it) }
        },
        "auto_connect_wait" to number(3..60),
        "auto_connect_rounds" to number(1..5),
        "auto_connect_prefer_higher" to ::onOff,
        "auto_connect_on_bt_on" to ::onOff,
        "earbuds_popup" to ::onOff,
        "ear_detection" to ::onOff,
        "low_battery_alert" to ::onOff,
        "low_battery_percent" to number(5..50)
    )
}
