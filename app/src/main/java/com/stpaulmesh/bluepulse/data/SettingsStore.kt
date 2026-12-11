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
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** A device the user starred, with an optional custom name and where/when it was last seen. */
data class Favorite(
    val nickname: String? = null,
    val lastSeenMs: Long = 0,
    val lat: Double? = null,
    val lon: Double? = null
)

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

    private val _autoReconnect = MutableStateFlow(prefs.getBoolean(KEY_RECONNECT, false))
    val autoReconnect: StateFlow<Boolean> = _autoReconnect

    private val _alertFavorites = MutableStateFlow(prefs.getBoolean(KEY_ALERT_FAV, true))
    val alertFavorites: StateFlow<Boolean> = _alertFavorites

    private val _alertNewDevices = MutableStateFlow(prefs.getBoolean(KEY_ALERT_NEW, false))
    val alertNewDevices: StateFlow<Boolean> = _alertNewDevices

    private val _favorites = MutableStateFlow(loadFavorites())
    val favorites: StateFlow<Map<String, Favorite>> = _favorites

    @Volatile
    private var trusted: Set<String> = prefs.getStringSet(KEY_TRUSTED, emptySet())!!.toSet()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _themeMode.value = mode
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
                lon = if (o.has("lon")) o.getDouble("lon") else null
            )
        }
    }.getOrDefault(emptyMap())

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_DYNAMIC = "dynamic_color"
        const val KEY_RECONNECT = "auto_reconnect"
        const val KEY_TRUSTED = "trusted_devices"
        const val KEY_FAVORITES = "favorites_json"
        const val KEY_ALERT_FAV = "alert_favorites"
        const val KEY_ALERT_NEW = "alert_new_devices"
    }
}
