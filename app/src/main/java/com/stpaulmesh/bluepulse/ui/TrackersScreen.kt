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

import android.bluetooth.BluetoothDevice
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.TrackerHistoryEntry
import com.stpaulmesh.bluepulse.ui.theme.TrackerAccent
import java.text.DateFormat
import java.util.Date

/** Manual tracker scan + every tracker ever seen, saved on the phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackersScreen(
    liveTrackers: List<DeviceRecord>,
    history: List<TrackerHistoryEntry>,
    isScanning: Boolean,
    onStartScanning: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenMap: (Double, Double, String) -> Unit,
    onClearHistory: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tracker Detection") },
                actions = {
                    if (history.isNotEmpty()) IconButton(onClick = { confirmClear = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Clear tracker history")
                    }
                }
            )
        },
        bottomBar = bottomBar
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    "Finds Apple Find My, Samsung SmartTag and Tile trackers. You're alerted when one stays near you for about " +
                        "10 minutes, or shows up at 3 different places (if Location is allowed). Everything stays on this phone.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (!isScanning) {
                item { Button(onClick = onStartScanning, modifier = Modifier.fillMaxWidth()) { Text("Scan for trackers now") } }
            }
            item { Text("Nearby right now (${liveTrackers.size})", style = MaterialTheme.typography.titleMedium) }
            if (liveTrackers.isEmpty()) {
                item {
                    Text(
                        if (isScanning) "No trackers detected nearby." else "Not scanning.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(liveTrackers, key = { "live-${it.address}" }) { d ->
                Card(
                    Modifier.fillMaxWidth().clickable { onOpenDevice(d.address) },
                    colors = if (d.possibleFollower) CardDefaults.cardColors(containerColor = TrackerAccent.copy(alpha = 0.18f)) else CardDefaults.cardColors()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.trackerType.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (d.possibleFollower) Badge("Following you?", TrackerAccent)
                        }
                        Text("${d.address} • ${d.rssi} dBm • ~${d.estimatedDistanceMeters} m", style = MaterialTheme.typography.bodySmall)
                        Text("Tap to open, then use Find to locate it.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                Spacer(Modifier.padding(top = 8.dp))
                Text("History (${history.size})", style = MaterialTheme.typography.titleMedium)
            }
            if (history.isEmpty()) {
                item { Text("No trackers recorded yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(history, key = { "hist-${it.address}" }) { e ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.type.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (e.flagged) Badge("Flagged", TrackerAccent)
                        }
                        Text(e.address, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "First ${fmt.format(Date(e.firstSeenMs))} • last ${fmt.format(Date(e.lastSeenMs))} • seen ${e.timesSeen}× • ${e.places.size} place(s)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (e.places.isNotEmpty()) {
                            Row {
                                e.places.takeLast(3).forEachIndexed { i, p ->
                                    OutlinedButton(onClick = { onOpenMap(p.lat, p.lon, "${e.type.label} sighting") }) {
                                        Text("Place ${e.places.size - minOf(3, e.places.size) + i + 1}")
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear tracker history?") },
            text = { Text("This permanently deletes every saved tracker sighting on this phone.") },
            confirmButton = { TextButton(onClick = { onClearHistory(); confirmClear = false }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

data class PairedDevice(val name: String, val address: String, val type: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairedDevicesScreen(devices: List<PairedDevice>, onBack: () -> Unit, onOpen: (String) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Paired devices") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (devices.isEmpty()) item { Text("No paired devices, or Bluetooth permission not granted yet.") }
            items(devices, key = { it.address }) { d ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(d.address) }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(d.name, style = MaterialTheme.typography.titleSmall)
                        Text("${d.address} • ${d.type}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

fun deviceTypeLabel(type: Int): String = when (type) {
    BluetoothDevice.DEVICE_TYPE_LE -> "Bluetooth LE"
    BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Classic"
    BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual mode"
    else -> "Unknown type"
}
