/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.BuildConfig
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    autoReconnect: Boolean,
    alertFavorites: Boolean,
    alertNewDevices: Boolean,
    alertLeftBehind: Boolean,
    onThemeMode: (ThemeMode) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onAutoReconnect: (Boolean) -> Unit,
    onAlertFavorites: (Boolean) -> Unit,
    onAlertNewDevices: (Boolean) -> Unit,
    onAlertLeftBehind: (Boolean) -> Unit,
    onOpenPaired: () -> Unit,
    updates: (@Composable () -> Unit)? = null,
    bottomBar: @Composable () -> Unit
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Settings") }) },
        bottomBar = bottomBar
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Display Theme", style = MaterialTheme.typography.titleMedium)
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(selected = themeMode == mode, onClick = { onThemeMode(mode) }, role = Role.RadioButton)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = themeMode == mode, onClick = null)
                            Text(mode.label, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingSwitch(
                            title = "Match wallpaper colors",
                            subtitle = "Material You dynamic color (not used in OLED black)",
                            checked = dynamicColor,
                            onChange = onDynamicColor
                        )
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Alerts", style = MaterialTheme.typography.titleMedium)
                    SettingSwitch(
                        title = "Favorite devices",
                        subtitle = "Notify when a favorite comes back in range",
                        checked = alertFavorites,
                        onChange = onAlertFavorites
                    )
                    SettingSwitch(
                        title = "Left-behind warning",
                        subtitle = "While scanning, warn if a favorite drops out of range for 2 minutes",
                        checked = alertLeftBehind,
                        onChange = onAlertLeftBehind
                    )
                    SettingSwitch(
                        title = "Every new device",
                        subtitle = "Notify the first time each device is heard this session (can be noisy)",
                        checked = alertNewDevices,
                        onChange = onAlertNewDevices
                    )
                    Text(
                        "Tracker warnings are always on.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Connections", style = MaterialTheme.typography.titleMedium)
                    SettingSwitch(
                        title = "Auto-Reconnect",
                        subtitle = "Re-open the GATT link automatically if it drops",
                        checked = autoReconnect,
                        onChange = onAutoReconnect
                    )
                    OutlinedButton(onClick = onOpenPaired, modifier = Modifier.padding(top = 8.dp)) { Text("Paired devices") }
                }
            }

            updates?.invoke()

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("About", style = MaterialTheme.typography.titleMedium)
                    Text("Blue Pulse ${BuildConfig.VERSION_NAME}")
                    Text("2.4 GHz Spectrum & BLE Diagnostic Tool", style = MaterialTheme.typography.bodySmall)
                    Text("Copyright © 2026 Christopher Ferguson", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Free software under the GNU General Public License v3.0 or later. " +
                            "This program comes with ABSOLUTELY NO WARRANTY.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
