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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import com.stpaulmesh.bluepulse.data.ConnectionEvent
import com.stpaulmesh.bluepulse.data.ConnectionHistoryStore
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import java.text.DateFormat
import java.util.Date

/**
 * Every connect / disconnect Android reported, newest first, plus a per-device summary with the
 * place the link last dropped — the usual clue to where a lost earbud or key fob is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionHistoryScreen(
    events: List<ConnectionEvent>,
    onlyAddress: String?,
    onBack: () -> Unit,
    onOpenMap: (Double, Double, String) -> Unit,
    onClear: () -> Unit
) {
    val shown = if (onlyAddress == null) events else events.filter { it.address == onlyAddress }
    val summaries = remember(shown) { ConnectionHistoryStore.summarize(shown) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (onlyAddress == null) "Connection history" else summaries.firstOrNull()?.name ?: onlyAddress) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = {
                    if (onlyAddress == null && events.isNotEmpty()) {
                        IconButton(onClick = { confirmClear = true }) { Icon(Icons.Filled.Delete, contentDescription = "Clear history") }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (shown.isEmpty()) {
                item {
                    Text(
                        "Nothing recorded yet. Blue Pulse logs every Bluetooth connection from now on, even when it's closed. " +
                            "Allow Location to also remember where each device disconnected."
                    )
                }
            }
            if (summaries.isNotEmpty()) item { Text("Devices", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading()) }
            items(summaries, key = { "s" + it.address }) { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.name ?: s.address, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(
                                if (s.connectedNow) "Connected" else "Disconnected",
                                color = if (s.connectedNow) LevelLow else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        s.lastConnectedMs?.let { Text("Last connected: ${fmt.format(Date(it))}", style = MaterialTheme.typography.bodySmall) }
                        s.lastDisconnectedMs?.let { Text("Last disconnected: ${fmt.format(Date(it))}", style = MaterialTheme.typography.bodySmall) }
                        Text(
                            "${s.totalConnections} connection${if (s.totalConnections == 1) "" else "s"} • ${formatDuration(s.totalConnectedMs)} connected in total",
                            style = MaterialTheme.typography.bodySmall
                        )
                        val lat = s.lastDisconnectLat
                        val lon = s.lastDisconnectLon
                        if (lat != null && lon != null) {
                            OutlinedButton(onClick = { onOpenMap(lat, lon, s.name ?: s.address) }, modifier = Modifier.padding(top = 4.dp)) {
                                Text("Where it disconnected")
                            }
                        }
                    }
                }
            }
            if (shown.isNotEmpty()) item { Text("Events", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading().padding(top = 8.dp)) }
            items(shown.take(200)) { e ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (e.connected) "▲" else "▼",
                        color = if (e.connected) LevelLow else LevelHigh,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Column(Modifier.weight(1f)) {
                        Text("${e.name ?: e.address} ${if (e.connected) "connected" else "disconnected"}", style = MaterialTheme.typography.bodyMedium)
                        Text(fmt.format(Date(e.timeMs)), style = MaterialTheme.typography.bodySmall)
                    }
                    val lat = e.lat
                    val lon = e.lon
                    if (lat != null && lon != null) {
                        TextButton(onClick = { onOpenMap(lat, lon, e.name ?: e.address) }) { Text("Map") }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear connection history?") },
            text = { Text("This deletes every saved connect and disconnect event on this phone.") },
            confirmButton = { TextButton(onClick = { onClear(); confirmClear = false }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes < 1 -> "<1 min"
        minutes < 60 -> "$minutes min"
        minutes < 48 * 60 -> "${minutes / 60} h ${minutes % 60} min"
        else -> "${minutes / (24 * 60)} days"
    }
}
