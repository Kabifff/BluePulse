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
import com.stpaulmesh.bluepulse.update.UpdateInterval
import com.stpaulmesh.bluepulse.update.UpdateMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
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

internal fun Favorite.toJson(): JSONObject = JSONObject().apply {
    nickname?.let { put("nickname", it) }
    put("lastSeenMs", lastSeenMs)
    lat?.let { put("lat", it) }
    lon?.let { put("lon", it) }
    if (owned) put("owned", true)
    trackerType?.let { put("trackerType", it) }
    battery?.let { put("battery", it) }
    if (watch) put("watch", true)
}

internal fun favoriteFromJson(o: JSONObject) = Favorite(
    nickname = o.optString("nickname").takeIf { it.isNotEmpty() },
    lastSeenMs = o.optLong("lastSeenMs"),
    lat = if (o.has("lat")) o.getDouble("lat") else null,
    lon = if (o.has("lon")) o.getDouble("lon") else null,
    owned = o.optBoolean("owned"),
    trackerType = o.optString("trackerType").takeIf { it.isNotEmpty() },
    battery = o.optString("battery").takeIf { it.isNotEmpty() },
    watch = o.optBoolean("watch")
)

internal fun SafePlace.toJson(): JSONObject =
    JSONObject().put("name", name).put("lat", lat).put("lon", lon).put("radius", radiusM)

internal fun safePlaceFromJson(o: JSONObject) =
    SafePlace(o.optString("name"), o.getDouble("lat"), o.getDouble("lon"), o.optInt("radius", SafePlace.DEFAULT_RADIUS_M))

internal fun Macro.toJson(): JSONObject = JSONObject().put("label", label).put("value", value).put("hex", hex)

internal fun macroFromJson(o: JSONObject) = Macro(o.optString("label"), o.optString("value"), o.optBoolean("hex"))

internal fun AudioRule.toJson(): JSONObject = JSONObject().apply {
    volumePercent?.let { put("volume", it) }
    put("resume", resumePlayback)
}

internal fun audioRuleFromJson(o: JSONObject) =
    AudioRule(if (o.has("volume")) o.getInt("volume") else null, o.optBoolean("resume"))

/** Small persistent settings: theme, alerts, favorites and the trusted-device list. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("bluepulse_settings", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(loadThemeMode())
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

    private val _updateMode = MutableStateFlow(
        prefs.getString(KEY_UPDATE_MODE, null)?.let(UpdateMode::fromPref)
            ?: if (prefs.getBoolean(KEY_UPDATES, false)) UpdateMode.AUTO_CHECK else UpdateMode.MANUAL
    )
    /** Opt-in: MANUAL until the user turns automatic updates on. */
    val updateMode: StateFlow<UpdateMode> = _updateMode

    private val _updatesEnabled = MutableStateFlow(_updateMode.value != UpdateMode.MANUAL)
    /** Backwards-compatible flag reflecting whether automatic update checking is opted in. */
    val updatesEnabled: StateFlow<Boolean> = _updatesEnabled

    private val _updateCheckOnStartup = MutableStateFlow(prefs.getBoolean(KEY_UPDATE_STARTUP, true))
    val updateCheckOnStartup: StateFlow<Boolean> = _updateCheckOnStartup

    private val _updateInterval = MutableStateFlow(
        UpdateInterval.fromPref(prefs.getString(KEY_UPDATE_INTERVAL, null))
    )
    val updateInterval: StateFlow<UpdateInterval> = _updateInterval

    fun setUpdateMode(mode: UpdateMode) {
        val autoOn = mode != UpdateMode.MANUAL
        prefs.edit()
            .putString(KEY_UPDATE_MODE, mode.prefValue)
            .putBoolean(KEY_UPDATES, autoOn)
            .apply()
        _updateMode.value = mode
        _updatesEnabled.value = autoOn
    }

    fun setUpdatesEnabled(enabled: Boolean) {
        val next = if (enabled) {
            if (_updateMode.value == UpdateMode.AUTO_INSTALL) UpdateMode.AUTO_INSTALL else UpdateMode.AUTO_CHECK
        } else {
            UpdateMode.MANUAL
        }
        setUpdateMode(next)
    }

    fun setUpdateCheckOnStartup(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UPDATE_STARTUP, enabled).apply()
        _updateCheckOnStartup.value = enabled
    }

    fun setUpdateInterval(interval: UpdateInterval) {
        prefs.edit().putString(KEY_UPDATE_INTERVAL, interval.prefValue).apply()
        _updateInterval.value = interval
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

    private fun safePlacesJson(list: List<SafePlace>) = JSONArray(list.map { it.toJson() }).toString()

    private fun saveSafePlaces(list: List<SafePlace>) {
        prefs.edit().putString(KEY_SAFE_PLACES, safePlacesJson(list)).apply()
        _safePlaces.value = list
    }

    private fun loadSafePlaces(): List<SafePlace> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_SAFE_PLACES, "[]")!!)
        (0 until arr.length()).map { safePlaceFromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun setMacro(index: Int, macro: Macro?) {
        val list = _macros.value.toMutableList()
        while (list.size <= index) list.add(Macro("", ""))
        list[index] = macro ?: Macro("", "")
        prefs.edit().putString(KEY_MACROS, macrosJson(list)).apply()
        _macros.value = list
    }

    private fun macrosJson(list: List<Macro>) = JSONArray(list.map { it.toJson() }).toString()

    private fun loadMacros(): List<Macro> {
        val stored = runCatching {
            val arr = JSONArray(prefs.getString(KEY_MACROS, null) ?: return@runCatching null)
            (0 until arr.length()).map { macroFromJson(arr.getJSONObject(it)) }
        }.getOrNull()
        return stored ?: List(MACRO_COUNT) { Macro("", "") }
    }

    fun audioRule(address: String): AudioRule? = _audioRules.value[address]

    @Synchronized
    fun setAudioRule(address: String, rule: AudioRule?) {
        val map = _audioRules.value.toMutableMap()
        if (rule == null || (rule.volumePercent == null && !rule.resumePlayback)) map.remove(address) else map[address] = rule
        prefs.edit().putString(KEY_AUDIO_RULES, audioRulesJson(map)).apply()
        _audioRules.value = map
    }

    private fun audioRulesJson(map: Map<String, AudioRule>) = JSONObject(map.mapValues { it.value.toJson() }).toString()

    private fun loadAudioRules(): Map<String, AudioRule> = runCatching {
        val root = JSONObject(prefs.getString(KEY_AUDIO_RULES, "{}")!!)
        root.keys().asSequence().associateWith { audioRuleFromJson(root.getJSONObject(it)) }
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

    private fun favoritesJson(map: Map<String, Favorite>) = JSONObject(map.mapValues { it.value.toJson() }).toString()

    private fun saveFavorites(map: Map<String, Favorite>) {
        prefs.edit().putString(KEY_FAVORITES, favoritesJson(map)).apply()
        _favorites.value = map
    }

    private fun loadFavorites(): Map<String, Favorite> = runCatching {
        val root = JSONObject(prefs.getString(KEY_FAVORITES, "{}")!!)
        root.keys().asSequence().associateWith { favoriteFromJson(root.getJSONObject(it)) }
    }.getOrDefault(emptyMap())

    private fun loadThemeMode(): ThemeMode =
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!) }.getOrDefault(ThemeMode.SYSTEM)

    // Backup and restore (see BackupCodec)

    /**
     * Everything here that goes in a backup file. The GitHub updater's switch stays out: a file must never
     * be what lets Blue Pulse go online.
     */
    @Synchronized
    fun forBackup(): BackupData = BackupData(
        settings = mapOf(
            KEY_THEME to _themeMode.value.name,
            KEY_DYNAMIC to _dynamicColor.value,
            KEY_RECONNECT to _autoReconnect.value,
            KEY_ALERT_FAV to _alertFavorites.value,
            KEY_ALERT_NEW to _alertNewDevices.value,
            KEY_ALERT_LEFT to _alertLeftBehind.value,
            hidLayout.key to hidLayout.value.joinToString(","),
            autoConnectOrder.key to autoConnectOrder.value.joinToString(",")
        ) + boolPrefs.associate { it.key to it.value } + intPrefs.associate { it.key to it.value },
        favorites = _favorites.value,
        trusted = trusted,
        safePlaces = _safePlaces.value,
        macros = _macros.value,
        audioRules = _audioRules.value
    )

    /**
     * Puts a backup's settings in place and adds its devices and places to the ones already here; nothing
     * on this phone is removed. All of it is written in one go. False if the phone couldn't save it.
     */
    @Synchronized
    fun restore(b: BackupData): Boolean {
        val edit = prefs.edit()
        b.settings.forEach { (key, v) ->
            when (v) {
                is Boolean -> edit.putBoolean(key, v)
                is Int -> edit.putInt(key, v)
                is String -> edit.putString(key, v)
            }
        }
        val favorites = _favorites.value + b.favorites.mapValues { (address, f) -> f.mergedWith(_favorites.value[address]) }
        val macros = (0 until maxOf(b.macros.size, _macros.value.size)).map { i ->
            b.macros.getOrNull(i)?.takeIf { it.value.isNotEmpty() } ?: _macros.value.getOrNull(i) ?: Macro("", "")
        }
        val saved = edit
            .putString(KEY_FAVORITES, favoritesJson(favorites))
            .putStringSet(KEY_TRUSTED, trusted + b.trusted)
            .putString(KEY_SAFE_PLACES, safePlacesJson((_safePlaces.value + b.safePlaces).distinct()))
            .putString(KEY_MACROS, macrosJson(macros))
            .putString(KEY_AUDIO_RULES, audioRulesJson(_audioRules.value + b.audioRules))
            .commit()
        reload()
        return saved
    }

    /** The backup's names win; where and when the device was last seen comes from whichever is newer. */
    private fun Favorite.mergedWith(here: Favorite?): Favorite {
        if (here == null) return this
        val (newer, older) = if (here.lastSeenMs > lastSeenMs) here to this else this to here
        val place = if (newer.lat != null && newer.lon != null) newer else older
        return Favorite(
            nickname = nickname ?: here.nickname,
            lastSeenMs = newer.lastSeenMs,
            lat = place.lat,
            lon = place.lon,
            owned = owned || here.owned,
            trackerType = trackerType ?: here.trackerType,
            battery = newer.battery ?: older.battery,
            watch = watch || here.watch
        )
    }

    private fun reload() {
        _themeMode.value = loadThemeMode()
        _dynamicColor.value = prefs.getBoolean(KEY_DYNAMIC, true)
        _autoReconnect.value = prefs.getBoolean(KEY_RECONNECT, false)
        _alertFavorites.value = prefs.getBoolean(KEY_ALERT_FAV, true)
        _alertNewDevices.value = prefs.getBoolean(KEY_ALERT_NEW, false)
        _alertLeftBehind.value = prefs.getBoolean(KEY_ALERT_LEFT, false)
        trusted = prefs.getStringSet(KEY_TRUSTED, emptySet())!!.toSet()
        _favorites.value = loadFavorites()
        _safePlaces.value = loadSafePlaces()
        _macros.value = loadMacros()
        _audioRules.value = loadAudioRules()
        boolPrefs.forEach { it.reload() }
        intPrefs.forEach { it.reload() }
        hidLayout.reload()
        autoConnectOrder.reload()
    }

    /** A saved on/off setting that the UI can watch. */
    inner class BoolPref(internal val key: String, private val default: Boolean) {
        private val flow = MutableStateFlow(prefs.getBoolean(key, default))
        val state: StateFlow<Boolean> = flow
        val value: Boolean get() = flow.value
        internal fun reload() { flow.value = prefs.getBoolean(key, default) }
        fun set(v: Boolean) {
            prefs.edit().putBoolean(key, v).apply()
            flow.value = v
        }
    }

    /** A saved number setting that the UI can watch. */
    inner class IntPref(internal val key: String, private val default: Int) {
        private val flow = MutableStateFlow(prefs.getInt(key, default))
        val state: StateFlow<Int> = flow
        val value: Int get() = flow.value
        internal fun reload() { flow.value = prefs.getInt(key, default) }
        fun set(v: Int) {
            prefs.edit().putInt(key, v).apply()
            flow.value = v
        }
    }

    /** A saved ordered list of strings (like Bluetooth addresses) that the UI can watch. */
    inner class StringListPref(internal val key: String) {
        private val flow = MutableStateFlow(load())
        private fun load() = prefs.getString(key, "").orEmpty().split(',').filter { it.isNotBlank() }
        internal fun reload() { flow.value = load() }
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

    // A setting added above belongs in one of these, and in BackupCodec's rules, to be backed up.
    private val boolPrefs = listOf(
        scanLogEnabled, autoConnectPreferHigher, autoConnectOnBluetoothOn, earbudsPopup, earDetection, lowBatteryAlert
    )
    private val intPrefs = listOf(scanLogDays, autoConnectWaitSec, autoConnectRounds, lowBatteryPercent)

    companion object {
        const val MACRO_COUNT = 6
        private const val KEY_ALERT_LEFT = "alert_left_behind"
        private const val KEY_SAFE_PLACES = "safe_places_json"
        private const val KEY_UPDATES = "updates_enabled"
        private const val KEY_UPDATE_MODE = "update_mode"
        private const val KEY_UPDATE_STARTUP = "update_check_on_startup"
        private const val KEY_UPDATE_INTERVAL = "update_check_interval"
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
