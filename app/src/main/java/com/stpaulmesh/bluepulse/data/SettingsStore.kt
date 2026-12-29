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
import com.stpaulmesh.bluepulse.domain.SafePlace
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * A device the user starred, with an optional custom name and where/when it was last seen.
 * [owned] marks a tracker the user said is theirs (like the Tile on their wallet): it's listed
 * under "My trackers" and never raises a "following you" alert. [trackerType] is the
 * [com.stpaulmesh.bluepulse.domain.TrackerType] name it was claimed as. [battery] is the last
 * [com.stpaulmesh.bluepulse.domain.TrackerBattery] name it reported. [watch] keeps a key finder
 * connected while scanning, so it beeps when the phone walks away and its button rings the phone.
 */
data class Favorite(
    val nickname: String? = null,
    val lastSeenMs: Long = 0,
    val lat: Double? = null,
    val lon: Double? = null,
    val owned: Boolean = false,
    val trackerType: String? = null,
    val battery: String? = null,
    val watch: Boolean = false
)

/** A saved terminal command: one tap sends [value] (text, or hex bytes when [hex]). */
data class Macro(val label: String, val value: String, val hex: Boolean = false)

/**
 * What to do when a paired audio device connects: set the media volume to [volumePercent]
 * (0-100, or null to leave it alone) and optionally press "play".
 */
data class AudioRule(val volumePercent: Int? = null, val resumePlayback: Boolean = false)

/** Small persistent settings: theme, alerts, favorites and the trusted-device list. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("bluepulse_settings", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!) }
            .getOrDefault(ThemeMode.SYSTEM)
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode

    private val _dynamicColor = MutableStateFlow(prefs.getBoolean(KEY_DYNAMIC, true))
    val dynamicColor: StateFlow<Boolean> = _dynamicColor

    /** The finder's sweep instructions were used once, so they stay folded. */
    private val _finderHelpSeen = MutableStateFlow(prefs.getBoolean(KEY_FINDER_HELP, false))
    val finderHelpSeen: StateFlow<Boolean> = _finderHelpSeen

    private val _autoReconnect = MutableStateFlow(prefs.getBoolean(KEY_RECONNECT, false))
    val autoReconnect: StateFlow<Boolean> = _autoReconnect

    private val _alertFavorites = MutableStateFlow(prefs.getBoolean(KEY_ALERT_FAV, true))
    val alertFavorites: StateFlow<Boolean> = _alertFavorites

    private val _alertNewDevices = MutableStateFlow(prefs.getBoolean(KEY_ALERT_NEW, false))
    val alertNewDevices: StateFlow<Boolean> = _alertNewDevices

    private val _favorites = MutableStateFlow(loadFavorites())
    val favorites: StateFlow<Map<String, Favorite>> = _favorites

    private val _alertLeftBehind = MutableStateFlow(prefs.getBoolean(KEY_ALERT_LEFT, false))
    val alertLeftBehind: StateFlow<Boolean> = _alertLeftBehind

    private val _safePlaces = MutableStateFlow(loadSafePlaces())
    /** Places where the left-behind warning stays quiet (home, work). */
    val safePlaces: StateFlow<List<SafePlace>> = _safePlaces

    private val _macros = MutableStateFlow(loadMacros())
    val macros: StateFlow<List<Macro>> = _macros

    private val _audioRules = MutableStateFlow(loadAudioRules())
    val audioRules: StateFlow<Map<String, AudioRule>> = _audioRules

    private val _updatesEnabled = MutableStateFlow(prefs.getBoolean(KEY_UPDATES, false))
    /** Opt-in: off until the user turns it on. While off, Blue Pulse never contacts the update server. */
    val updatesEnabled: StateFlow<Boolean> = _updatesEnabled

    fun setUpdatesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UPDATES, enabled).apply()
        _updatesEnabled.value = enabled
    }

    var lastUpdateCheckMs: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()

    @Volatile
    private var trusted: Set<String> = prefs.getStringSet(KEY_TRUSTED, emptySet())!!.toSet()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _themeMode.value = mode
    }

    fun setFinderHelpSeen() {
        prefs.edit().putBoolean(KEY_FINDER_HELP, true).apply()
        _finderHelpSeen.value = true
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC, enabled).apply()
        _dynamicColor.value = enabled
    }

    fun setAutoReconnect(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RECONNECT, enabled).apply()
        _autoReconnect.value = enabled
    }

    fun setAlertFavorites(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALERT_FAV, enabled).apply()
        _alertFavorites.value = enabled
    }

    fun setAlertNewDevices(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALERT_NEW, enabled).apply()
        _alertNewDevices.value = enabled
    }

    fun setAlertLeftBehind(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALERT_LEFT, enabled).apply()
        _alertLeftBehind.value = enabled
    }

    @Synchronized
    fun addSafePlace(place: SafePlace) = saveSafePlaces(_safePlaces.value + place)

    @Synchronized
    fun removeSafePlace(place: SafePlace) = saveSafePlaces(_safePlaces.value - place)

    private fun saveSafePlaces(list: List<SafePlace>) {
        val arr = org.json.JSONArray()
        list.forEach { p -> arr.put(JSONObject().put("name", p.name).put("lat", p.lat).put("lon", p.lon).put("radius", p.radiusM)) }
        prefs.edit().putString(KEY_SAFE_PLACES, arr.toString()).apply()
        _safePlaces.value = list
    }

    private fun loadSafePlaces(): List<SafePlace> = runCatching {
        val arr = org.json.JSONArray(prefs.getString(KEY_SAFE_PLACES, "[]")!!)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SafePlace(o.optString("name"), o.getDouble("lat"), o.getDouble("lon"), o.optInt("radius", SafePlace.DEFAULT_RADIUS_M))
        }
    }.getOrDefault(emptyList())

    @Synchronized
    fun setMacro(index: Int, macro: Macro?) {
        val list = _macros.value.toMutableList()
        while (list.size <= index) list.add(Macro("", ""))
        list[index] = macro ?: Macro("", "")
        val arr = org.json.JSONArray()
        list.forEach { m -> arr.put(JSONObject().put("label", m.label).put("value", m.value).put("hex", m.hex)) }
        prefs.edit().putString(KEY_MACROS, arr.toString()).apply()
        _macros.value = list
    }

    private fun loadMacros(): List<Macro> {
        val stored = runCatching {
            val arr = org.json.JSONArray(prefs.getString(KEY_MACROS, null) ?: return@runCatching null)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Macro(o.optString("label"), o.optString("value"), o.optBoolean("hex"))
            }
        }.getOrNull()
        return stored ?: List(MACRO_COUNT) { Macro("", "") }
    }

    fun audioRule(address: String): AudioRule? = _audioRules.value[address]

    @Synchronized
    fun setAudioRule(address: String, rule: AudioRule?) {
        val map = _audioRules.value.toMutableMap()
        if (rule == null || (rule.volumePercent == null && !rule.resumePlayback)) map.remove(address) else map[address] = rule
        val root = JSONObject()
        map.forEach { (addr, r) ->
            root.put(addr, JSONObject().apply {
                r.volumePercent?.let { put("volume", it) }
                put("resume", r.resumePlayback)
            })
        }
        prefs.edit().putString(KEY_AUDIO_RULES, root.toString()).apply()
        _audioRules.value = map
    }

    private fun loadAudioRules(): Map<String, AudioRule> = runCatching {
        val root = JSONObject(prefs.getString(KEY_AUDIO_RULES, "{}")!!)
        root.keys().asSequence().associateWith { addr ->
            val o = root.getJSONObject(addr)
            AudioRule(if (o.has("volume")) o.getInt("volume") else null, o.optBoolean("resume"))
        }
    }.getOrDefault(emptyMap())

    fun isTrusted(address: String): Boolean = address in trusted

    @Synchronized
    fun setTrusted(address: String, value: Boolean) {
        trusted = if (value) trusted + address else trusted - address
        prefs.edit().putStringSet(KEY_TRUSTED, trusted).apply()
    }

    fun favorite(address: String): Favorite? = _favorites.value[address]

    @Synchronized
    fun setFavorite(address: String, favorite: Boolean) {
        val map = _favorites.value.toMutableMap()
        if (favorite) map.putIfAbsent(address, Favorite()) else map.remove(address)
        saveFavorites(map)
    }

    @Synchronized
    fun rename(address: String, nickname: String?) {
        val map = _favorites.value.toMutableMap()
        val current = map[address] ?: Favorite()
        map[address] = current.copy(nickname = nickname?.trim()?.takeIf { it.isNotEmpty() })
        saveFavorites(map)
    }

    /** Saves a tracker as the user's own, under [nickname] (like "Wallet"). */
    @Synchronized
    fun claimTracker(address: String, nickname: String, trackerType: String) {
        val current = _favorites.value[address] ?: Favorite()
        val updated = current.copy(
            nickname = nickname.trim().takeIf { it.isNotEmpty() } ?: current.nickname,
            owned = true,
            trackerType = trackerType
        )
        saveFavorites(_favorites.value + (address to updated))
    }

    /** Undoes [claimTracker]: the device stays a favorite, but is no longer "mine". */
    @Synchronized
    fun unclaimTracker(address: String) {
        val current = _favorites.value[address] ?: return
        saveFavorites(_favorites.value + (address to current.copy(owned = false, watch = false)))
    }

    /** Remembers the battery level a saved tracker last reported. */
    @Synchronized
    fun setFavoriteBattery(address: String, battery: String?) {
        val current = _favorites.value[address] ?: return
        if (current.battery == battery) return
        saveFavorites(_favorites.value + (address to current.copy(battery = battery)))
    }

    /** Keeps a key finder connected while scanning (see [Favorite.watch]). */
    @Synchronized
    fun setWatch(address: String, watch: Boolean) {
        val current = _favorites.value[address] ?: return
        saveFavorites(_favorites.value + (address to current.copy(watch = watch)))
    }

    @Synchronized
    fun markFavoriteSeen(address: String, timeMs: Long, lat: Double?, lon: Double?) {
        val current = _favorites.value[address] ?: return
        val updated = current.copy(lastSeenMs = timeMs, lat = lat ?: current.lat, lon = lon ?: current.lon)
        saveFavorites(_favorites.value + (address to updated))
    }

    private fun saveFavorites(map: Map<String, Favorite>) {
        val root = JSONObject()
        map.forEach { (addr, f) ->
            root.put(addr, JSONObject().apply {
                f.nickname?.let { put("nickname", it) }
                put("lastSeenMs", f.lastSeenMs)
                f.lat?.let { put("lat", it) }
                f.lon?.let { put("lon", it) }
                if (f.owned) put("owned", true)
                f.trackerType?.let { put("trackerType", it) }
                f.battery?.let { put("battery", it) }
                if (f.watch) put("watch", true)
            })
        }
        prefs.edit().putString(KEY_FAVORITES, root.toString()).apply()
        _favorites.value = map
    }

    private fun loadFavorites(): Map<String, Favorite> = runCatching {
        val root = JSONObject(prefs.getString(KEY_FAVORITES, "{}")!!)
        root.keys().asSequence().associateWith { addr ->
            val o = root.getJSONObject(addr)
            Favorite(
                nickname = o.optString("nickname").takeIf { it.isNotEmpty() },
                lastSeenMs = o.optLong("lastSeenMs"),
                lat = if (o.has("lat")) o.getDouble("lat") else null,
                lon = if (o.has("lon")) o.getDouble("lon") else null,
                owned = o.optBoolean("owned"),
                trackerType = o.optString("trackerType").takeIf { it.isNotEmpty() },
                battery = o.optString("battery").takeIf { it.isNotEmpty() },
                watch = o.optBoolean("watch")
            )
        }
    }.getOrDefault(emptyMap())

    /** A saved on/off setting that the UI can watch. */
    inner class BoolPref(private val key: String, default: Boolean) {
        private val flow = MutableStateFlow(prefs.getBoolean(key, default))
        val state: StateFlow<Boolean> = flow
        val value: Boolean get() = flow.value
        fun set(v: Boolean) {
            prefs.edit().putBoolean(key, v).apply()
            flow.value = v
        }
    }

    /** A saved number setting that the UI can watch. */
    inner class IntPref(private val key: String, default: Int) {
        private val flow = MutableStateFlow(prefs.getInt(key, default))
        val state: StateFlow<Int> = flow
        val value: Int get() = flow.value
        fun set(v: Int) {
            prefs.edit().putInt(key, v).apply()
            flow.value = v
        }
    }

    /** A saved ordered list of strings (like Bluetooth addresses) that the UI can watch. */
    inner class StringListPref(private val key: String) {
        private val flow = MutableStateFlow(prefs.getString(key, "").orEmpty().split(',').filter { it.isNotBlank() })
        val state: StateFlow<List<String>> = flow
        val value: List<String> get() = flow.value
        fun set(v: List<String>) {
            val clean = v.map { it.trim() }.filter { it.isNotEmpty() && ',' !in it }.distinct()
            prefs.edit().putString(key, clean.joinToString(",")).apply()
            flow.value = clean
        }
    }

    // Scan log
    /** Keep a long-term, per-minute log of every device heard while scanning. */
    val scanLogEnabled = BoolPref("scan_log_enabled", false)
    /** Days the scan log keeps: 1, 7 or 30. */
    val scanLogDays = IntPref("scan_log_days", 7)

    // Bluetooth remote
    /** Keyboard layout of the computer the remote types on (a [com.stpaulmesh.bluepulse.hid.KeyboardLayout] name). */
    val hidLayout = StringListPref("hid_layout")

    // Auto-connect
    /** Audio devices to connect, most wanted first. */
    val autoConnectOrder = StringListPref("auto_connect_order")
    /** Seconds to wait for each device before trying the next. */
    val autoConnectWaitSec = IntPref("auto_connect_wait", 8)
    /** Rounds through the list before giving up. */
    val autoConnectRounds = IntPref("auto_connect_rounds", 2)
    /** Switch to a device higher on the list even when a lower one is already connected. */
    val autoConnectPreferHigher = BoolPref("auto_connect_prefer_higher", false)
    /** Run when Bluetooth is turned on (while Blue Pulse is running in the background). */
    val autoConnectOnBluetoothOn = BoolPref("auto_connect_on_bt_on", true)

    // Earbuds (AirPods / Beats)
    /** Show a notification with each earbud's and the case's battery when they connect. */
    val earbudsPopup = BoolPref("earbuds_popup", true)
    /** Pause media when an earbud comes out of an ear, and resume when it goes back. */
    val earDetection = BoolPref("ear_detection", false)

    // Battery history
    /** Warn once when a Bluetooth device's battery drops below [lowBatteryPercent]. */
    val lowBatteryAlert = BoolPref("low_battery_alert", true)
    val lowBatteryPercent = IntPref("low_battery_percent", 20)

    companion object {
        const val MACRO_COUNT = 6
        private const val KEY_ALERT_LEFT = "alert_left_behind"
        private const val KEY_SAFE_PLACES = "safe_places_json"
        private const val KEY_UPDATES = "updates_enabled"
        private const val KEY_LAST_UPDATE_CHECK = "last_update_check"
        private const val KEY_MACROS = "terminal_macros"
        private const val KEY_AUDIO_RULES = "audio_rules"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_FINDER_HELP = "finder_help_seen"
        private const val KEY_DYNAMIC = "dynamic_color"
        private const val KEY_RECONNECT = "auto_reconnect"
        private const val KEY_TRUSTED = "trusted_devices"
        private const val KEY_FAVORITES = "favorites_json"
        private const val KEY_ALERT_FAV = "alert_favorites"
        private const val KEY_ALERT_NEW = "alert_new_devices"
    }
}
