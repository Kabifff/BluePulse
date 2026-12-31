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

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.AudioRule
import com.stpaulmesh.bluepulse.data.PairedDeviceInfo
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import kotlinx.coroutines.delay

/** Paired devices with live battery, connection, profiles and codec; audio connect, unpair and volume rules. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceManagerScreen(
    devices: List<PairedDeviceInfo>,
    audioRules: Map<String, AudioRule>,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onFindLastPlace: (String) -> Unit,
    onConnectAudio: (String, Boolean) -> Unit,
    onUnpair: (String) -> Unit,
    onSetRule: (String, AudioRule?) -> Unit,
    currentVolume: () -> Int,
    onOpenBluetoothSettings: () -> Unit
) {
    var confirmUnpair by remember { mutableStateOf<PairedDeviceInfo?>(null) }
    var ruleFor by remember { mutableStateOf<PairedDeviceInfo?>(null) }

    // Battery and link state change on their own; poll gently while the screen is open.
    LaunchedEffect(Unit) {
        while (true) {
            onRefresh()
            delay(5_000)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Paired devices") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = { IconButton(onClick = onRefresh) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") } }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (devices.isEmpty()) {
                item {
                    Column {
                        Text("No paired devices, or Bluetooth permission not granted yet.")
                        OutlinedButton(onClick = onOpenBluetoothSettings, modifier = Modifier.padding(top = 8.dp)) { Text("Open Bluetooth settings") }
                    }
                }
            }
            items(devices, key = { it.address }) { d ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.name, style = MaterialTheme.typography.titleMedium)
                                Text("${d.address} • ${d.type} • ${d.category}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                if (d.connected) "Connected" else "Not connected",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (d.connected) LevelLow else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        d.batteryPercent?.let { pct ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Battery $pct%", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
                                LinearProgressIndicator(
                                    progress = { pct / 100f },
                                    modifier = Modifier.weight(1f),
                                    color = if (pct <= 20) LevelHigh else LevelLow
                                )
                            }
                        }
                        if (d.profiles.isNotEmpty()) Text("Using: ${d.profiles.joinToString()}", style = MaterialTheme.typography.bodySmall)
                        d.codec?.let { Text("Codec: $it", style = MaterialTheme.typography.bodySmall) }
                        audioRules[d.address]?.let { r ->
                            Text(
                                "On connect: " + listOfNotNull(
                                    r.volumePercent?.let { "volume $it%" },
                                    if (r.resumePlayback) "press play" else null
                                ).joinToString(", "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                            if (d.isAudio) {
                                Button(onClick = { onConnectAudio(d.address, !d.connected) }) {
                                    Text(if (d.connected) "Disconnect" else "Connect")
                                }
                                OutlinedButton(onClick = { ruleFor = d }) { Text("Volume") }
                            } else {
                                Button(onClick = { onOpen(d.address) }) { Text("Details") }
                            }
                            OutlinedButton(onClick = { onFindLastPlace(d.address) }) { Text("History") }
                        }
                        TextButton(onClick = { confirmUnpair = d }) { Text("Unpair", color = LevelHigh) }
                    }
                }
            }
            item {
                Text(
                    "Battery shows only for devices that report it to Android (most earbuds and headsets do). " +
                        "Some phones don't let apps connect audio or remove pairings; Blue Pulse will say so.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }

    confirmUnpair?.let { d ->
        AlertDialog(
            onDismissRequest = { confirmUnpair = null },
            title = { Text("Unpair ${d.name}?") },
            text = { Text("You'll need to pair it again before it can reconnect.") },
            confirmButton = { TextButton(onClick = { onUnpair(d.address); confirmUnpair = null }) { Text("Unpair") } },
            dismissButton = { TextButton(onClick = { confirmUnpair = null }) { Text("Cancel") } }
        )
    }

    ruleFor?.let { d ->
        val existing = audioRules[d.address]
        var useVolume by remember(d.address) { mutableStateOf(existing?.volumePercent != null) }
        var volume by remember(d.address) { mutableFloatStateOf((existing?.volumePercent ?: currentVolume()).toFloat()) }
        var resume by remember(d.address) { mutableStateOf(existing?.resumePlayback ?: false) }
        AlertDialog(
            onDismissRequest = { ruleFor = null },
            title = { Text("When ${d.name} connects") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.switchRow(useVolume, { useVolume = it }), verticalAlignment = Alignment.CenterVertically) {
                        Text("Set media volume", Modifier.weight(1f))
                        Switch(checked = useVolume, onCheckedChange = null)
                    }
                    if (useVolume) {
                        Text("${volume.toInt()}%")
                        Slider(value = volume, onValueChange = { volume = it }, valueRange = 0f..100f,
                            modifier = Modifier.semantics { contentDescription = "Media volume"; stateDescription = "${volume.toInt()}%" })
                        TextButton(onClick = { volume = currentVolume().toFloat() }) { Text("Use current volume") }
                    }
                    Row(Modifier.switchRow(resume, { resume = it }), verticalAlignment = Alignment.CenterVertically) {
                        Text("Start playback (press play)", Modifier.weight(1f))
                        Switch(checked = resume, onCheckedChange = null)
                    }
                    Text("Works even when Blue Pulse is closed.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSetRule(d.address, AudioRule(if (useVolume) volume.toInt() else null, resume))
                    ruleFor = null
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (existing != null) TextButton(onClick = { onSetRule(d.address, null); ruleFor = null }) { Text("Remove") }
                    TextButton(onClick = { ruleFor = null }) { Text("Cancel") }
                }
            }
        )
    }
}
