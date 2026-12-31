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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.BuildConfig
import com.stpaulmesh.bluepulse.domain.SafePlace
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
    bottomBar: @Composable () -> Unit,
    safePlaces: List<SafePlace> = emptyList(),
    onAddSafePlace: (name: String, radiusM: Int) -> Unit = { _, _ -> },
    onRemoveSafePlace: (SafePlace) -> Unit = {},
    /** The Tile sign-in card, in the GitHub build only. */
    tileAccount: (@Composable () -> Unit)? = null,
    backup: (@Composable () -> Unit)? = null
) {
    var showSafePlaces by remember { mutableStateOf(false) }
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
                    Text("Display Theme", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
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
                    Text("Alerts", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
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
                    OutlinedButton(onClick = { showSafePlaces = true }, modifier = Modifier.padding(top = 4.dp)) {
                        Text(if (safePlaces.isEmpty()) "Safe places (home, work)…" else "Safe places (${safePlaces.size})…")
                    }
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
                    Text("Connections", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
                    SettingSwitch(
                        title = "Auto-Reconnect",
                        subtitle = "Re-open the GATT link automatically if it drops",
                        checked = autoReconnect,
                        onChange = onAutoReconnect
                    )
                    OutlinedButton(onClick = onOpenPaired, modifier = Modifier.padding(top = 8.dp)) { Text("Paired devices") }
                }
            }

            backup?.invoke()

            tileAccount?.invoke()

            updates?.invoke()

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("About", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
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

    if (showSafePlaces) {
        SafePlacesDialog(
            places = safePlaces,
            onAdd = onAddSafePlace,
            onRemove = onRemoveSafePlace,
            onDismiss = { showSafePlaces = false }
        )
    }
}

/** Home, work…: places where the left-behind warning waits until you leave. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SafePlacesDialog(
    places: List<SafePlace>,
    onAdd: (String, Int) -> Unit,
    onRemove: (SafePlace) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var radius by remember { mutableIntStateOf(SafePlace.DEFAULT_RADIUS_M) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Safe places") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "At a safe place, Blue Pulse won't warn that you left something behind. If you then leave without it, " +
                        "the warning comes once you're away. Uses the phone's last known location.",
                    style = MaterialTheme.typography.bodySmall
                )
                places.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name)
                            Text("Within ${p.radiusM} m", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { onRemove(p) }) { Text("Remove") }
                    }
                }
                Text("Add where you are now", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                OutlinedTextField(value = name, onValueChange = { name = it.take(30) }, singleLine = true, label = { Text("Name (Home, Work…)") })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SafePlace.RADIUS_CHOICES.forEach { r ->
                        if (r == radius) Button(onClick = { radius = r }) { Text("$r m") }
                        else OutlinedButton(onClick = { radius = r }) { Text("$r m") }
                    }
                }
                Button(onClick = { onAdd(name, radius); name = "" }) { Text("Add this place") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).switchRow(checked, onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
