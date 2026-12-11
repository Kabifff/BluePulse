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

/** Small persistent settings: theme, dynamic color, auto-reconnect and the trusted-device list. */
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

    fun isTrusted(address: String): Boolean = address in trusted

    @Synchronized
    fun setTrusted(address: String, value: Boolean) {
        trusted = if (value) trusted + address else trusted - address
        prefs.edit().putStringSet(KEY_TRUSTED, trusted).apply()
    }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_DYNAMIC = "dynamic_color"
        const val KEY_RECONNECT = "auto_reconnect"
        const val KEY_TRUSTED = "trusted_devices"
    }
}
