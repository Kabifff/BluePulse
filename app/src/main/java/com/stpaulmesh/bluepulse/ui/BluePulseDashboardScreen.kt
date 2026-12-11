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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.domain.InterferenceLevel
import com.stpaulmesh.bluepulse.domain.InterferenceReport
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.LevelMedium
import com.stpaulmesh.bluepulse.ui.theme.LevelSevere
import com.stpaulmesh.bluepulse.ui.theme.TrackerAccent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BluePulseDashboardScreen(
    viewModel: MainViewModel,
    onStartScanning: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onExport: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("") }
    val query = filter.trim().lowercase()
    val shown = state.devices.filter {
        query.isEmpty() || it.displayName.lowercase().contains(query) || it.address.lowercase().contains(query)
    }
    val now = System.currentTimeMillis()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Blue Pulse - Spectrum Diagnostic") },
                actions = {
                    IconButton(onClick = onExport, enabled = state.devices.isNotEmpty()) {
                        Icon(Icons.Filled.Share, contentDescription = "Export CSV log")
                    }
                    IconButton(onClick = viewModel::clearDevices) {
                        Icon(Icons.Filled.Delete, contentDescription = "Clear device table")
                    }
                }
            )
        },
        bottomBar = bottomBar
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { if (state.isScanning) viewModel.stopScanning() else onStartScanning() },
                        colors = if (state.isScanning) {
                            ButtonDefaults.buttonColors(containerColor = LevelSevere, contentColor = Color.White)
                        } else ButtonDefaults.buttonColors()
                    ) {
                        Text(if (state.isScanning) "Stop Monitor" else "Start Monitor")
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto-Reconnect", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = state.autoReconnectEnabled,
                            onCheckedChange = { viewModel.toggleAutoReconnect(it) }
                        )
                    }
                }
            }

            state.error?.let { err ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(err, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }

            item { ReportCard(state.interferenceReport, state.isScanning) }

            if (state.followerAlerts.isNotEmpty()) {
                item { FollowerCard(state.followerAlerts, onOpenDevice) }
            }

            item {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    label = { Text("Filter MAC / Name") },
                    placeholder = { Text("e.g. Meshtastic, Heltec…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Text(
                    "Detected RF Sources (${shown.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (shown.isEmpty()) {
                item {
                    Text(
                        if (state.isScanning) "Listening… devices appear as they advertise."
                        else "Tap Start Monitor to scan the 2.4 GHz band for Bluetooth LE devices.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }

            items(shown, key = { it.address }) { device ->
                DeviceRow(device, now) { onOpenDevice(device.address) }
            }
        }
    }
}

fun levelColor(level: InterferenceLevel): Color = when (level) {
    InterferenceLevel.LOW -> LevelLow
    InterferenceLevel.MEDIUM -> LevelMedium
    InterferenceLevel.HIGH -> LevelHigh
    InterferenceLevel.SEVERE -> LevelSevere
}

@Composable
private fun ReportCard(report: InterferenceReport?, scanning: Boolean) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (report == null || (!scanning && report.deviceCount == 0)) {
                Text("Status: IDLE", style = MaterialTheme.typography.titleLarge)
                Text("Not monitoring.", style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = levelColor(report.level), modifier = Modifier.size(14.dp), shape = CircleShape) {}
                Spacer(Modifier.width(8.dp))
                Text("Status: ${report.level}", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.padding(top = 4.dp))
            Text("Active Devices: ${report.deviceCount}")
            Text("Mean RSSI: ${"%.1f".format(report.averageRssi)} dBm")
            Text("Variance: ${"%.1f".format(report.variance)}")
            Spacer(modifier = Modifier.padding(top = 8.dp))
            Text("Guidance: ${report.recommendedAction}", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun FollowerCard(alerts: List<TrackerAlert>, onOpenDevice: (String) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = TrackerAccent.copy(alpha = 0.18f))
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = TrackerAccent)
                Spacer(Modifier.width(8.dp))
                Text("Possible tracker following you", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            alerts.forEach { a ->
                val minutes = (a.lastSeenMs - a.firstSeenMs) / 60_000
                Text(
                    "${a.type.label} • ${a.deviceAddress} • near you for $minutes min",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDevice(a.deviceAddress) }
                        .padding(vertical = 6.dp)
                )
            }
            Text(
                "Tap one to open the proximity radar and audio finder.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun DeviceRow(device: DeviceRecord, now: Long, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (device.trackerType.isTracker) Badge(device.trackerType.label, TrackerAccent)
                if (device.isTrusted) {
                    Spacer(Modifier.width(4.dp))
                    Badge("Trusted", LevelLow)
                }
            }
            Text("MAC: ${device.address}", style = MaterialTheme.typography.bodySmall)
            val ago = ((now - device.lastSeenMs) / 1000).coerceAtLeast(0)
            Text(
                "RSSI: ${device.rssi} dBm  •  ~${device.estimatedDistanceMeters} m  •  seen ${ago}s ago",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
fun Badge(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.2f), shape = RoundedCornerShape(50)) {
        Text(
            text,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
