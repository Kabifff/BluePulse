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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.RadioKind
import com.stpaulmesh.bluepulse.domain.InterferenceLevel
import com.stpaulmesh.bluepulse.domain.InterferenceReport
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.LevelMedium
import com.stpaulmesh.bluepulse.ui.theme.LevelSevere
import com.stpaulmesh.bluepulse.ui.theme.TrackerAccent
import kotlin.math.roundToInt

enum class SortOrder(val label: String) { SIGNAL("Signal"), NAME("Name"), LAST_SEEN("Last seen"), FIRST_SEEN("First seen") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BluePulseDashboardScreen(
    viewModel: MainViewModel,
    onStartScanning: () -> Unit,
    onClassicScan: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenPaired: () -> Unit,
    onExport: () -> Unit,
    bottomBar: @Composable () -> Unit,
    onOpenInterference: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("") }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    var onlyTrackers by rememberSaveable { mutableStateOf(false) }
    var onlyBeacons by rememberSaveable { mutableStateOf(false) }
    var onlyConnectable by rememberSaveable { mutableStateOf(false) }
    var onlyNamed by rememberSaveable { mutableStateOf(false) }
    var hideTrusted by rememberSaveable { mutableStateOf(false) }
    var minRssi by rememberSaveable { mutableFloatStateOf(-100f) }
    var sort by rememberSaveable { mutableStateOf(SortOrder.SIGNAL) }
    var menuOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }

    val query = filter.trim().lowercase()
    val shown = state.devices.filter {
        (query.isEmpty() || it.displayName.lowercase().contains(query) || it.address.lowercase().contains(query) ||
            (it.companyName?.lowercase()?.contains(query) ?: false)) &&
            it.rssi >= minRssi &&
            (!onlyFavorites || it.isFavorite) &&
            (!onlyTrackers || it.trackerType.isTracker) &&
            (!onlyBeacons || it.beacon != null) &&
            (!onlyConnectable || it.isConnectable) &&
            (!onlyNamed || it.name != null || it.nickname != null) &&
            (!hideTrusted || !it.isTrusted)
    }.let { list ->
        when (sort) {
            SortOrder.SIGNAL -> list.sortedByDescending { it.rssi }
            SortOrder.NAME -> list.sortedBy { it.displayName.lowercase() }
            SortOrder.LAST_SEEN -> list.sortedByDescending { it.lastSeenMs }
            SortOrder.FIRST_SEEN -> list.sortedBy { it.firstSeenMs }
        }
    }.sortedByDescending { it.isFavorite } // favorites always first
    val activeFilters = listOf(onlyFavorites, onlyTrackers, onlyBeacons, onlyConnectable, onlyNamed, hideTrusted).count { it } +
        (if (minRssi > -100f) 1 else 0)
    val now = System.currentTimeMillis()

    Scaffold(
        topBar = {
            TopAppBar(
                // The full name wrapped onto three lines (and was cut off) on narrower phones.
                title = { Text("Blue Pulse", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(onClick = onExport, enabled = state.devices.isNotEmpty()) {
                        Icon(Icons.Filled.Share, contentDescription = "Export CSV log")
                    }
                    IconButton(onClick = viewModel::clearDevices) {
                        Icon(Icons.Filled.Delete, contentDescription = "Clear device table")
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (state.classicScanning) "Classic scan running…" else "Classic Bluetooth scan (12 s)") },
                                enabled = !state.classicScanning,
                                onClick = { menuOpen = false; onClassicScan() }
                            )
                            DropdownMenuItem(text = { Text("Paired devices") }, onClick = { menuOpen = false; onOpenPaired() })
                        }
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

            item { ReportCard(state.interferenceReport, state.isScanning, onOpenInterference) }

            if (state.followerAlerts.isNotEmpty()) {
                item { FollowerCard(state.followerAlerts, onOpenDevice) }
            }

            item {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    label = { Text("Filter name / MAC / maker") },
                    placeholder = { Text("e.g. Meshtastic, Heltec…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showFilters = !showFilters }) {
                        Text(if (showFilters) "Hide filters" else "Filters${if (activeFilters > 0) " ($activeFilters)" else ""}")
                    }
                    Spacer(Modifier.weight(1f))
                    Box {
                        TextButton(onClick = { sortOpen = true }) { Text("Sort: ${sort.label}") }
                        DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                            SortOrder.entries.forEach { o ->
                                DropdownMenuItem(text = { Text(o.label) }, onClick = { sort = o; sortOpen = false })
                            }
                        }
                    }
                }
            }

            if (showFilters) {
                item {
                    Column {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(onlyFavorites, { onlyFavorites = !onlyFavorites }, label = { Text("Favorites") })
                            FilterChip(onlyTrackers, { onlyTrackers = !onlyTrackers }, label = { Text("Trackers") })
                            FilterChip(onlyBeacons, { onlyBeacons = !onlyBeacons }, label = { Text("Beacons") })
                            FilterChip(onlyConnectable, { onlyConnectable = !onlyConnectable }, label = { Text("Connectable") })
                            FilterChip(onlyNamed, { onlyNamed = !onlyNamed }, label = { Text("Has a name") })
                            FilterChip(hideTrusted, { hideTrusted = !hideTrusted }, label = { Text("Hide trusted") })
                        }
                        Text("Minimum signal: ${minRssi.roundToInt()} dBm", style = MaterialTheme.typography.bodySmall)
                        Slider(value = minRssi, onValueChange = { minRssi = it }, valueRange = -100f..-30f)
                    }
                }
            }

            item {
                Text(
                    "Detected RF Sources (${shown.size}${if (shown.size != state.devices.size) " of ${state.devices.size}" else ""})" +
                        if (state.classicScanning) " • classic scan running" else "",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (shown.isEmpty()) {
                item {
                    Text(
                        when {
                            state.devices.isNotEmpty() -> "No devices match your filters."
                            state.isScanning -> "Listening… devices appear as they advertise."
                            else -> "Tap Start Monitor to scan the 2.4 GHz band for Bluetooth LE devices."
                        },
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
private fun ReportCard(report: InterferenceReport?, scanning: Boolean, onOpenInterference: () -> Unit) {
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
            TextButton(onClick = onOpenInterference, contentPadding = PaddingValues(0.dp)) {
                Text("What's causing it, and how to fix it →")
            }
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
                    "${a.type.label} • ${a.deviceAddress} • near you for $minutes min" +
                        if (a.distinctPlaces >= 2) " at ${a.distinctPlaces} places" else "",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDevice(a.deviceAddress) }
                        .padding(vertical = 6.dp)
                )
            }
            Text("Tap one to open it, then use Find.", style = MaterialTheme.typography.bodySmall)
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
                if (device.isFavorite) {
                    Icon(Icons.Filled.Favorite, contentDescription = "Favorite", tint = LevelHigh, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (device.trackerType.isTracker) Badge(device.trackerType.label, TrackerAccent)
                device.beacon?.let {
                    Spacer(Modifier.width(4.dp))
                    Badge(it.kind, MaterialTheme.colorScheme.tertiary)
                }
                if (device.kind == RadioKind.CLASSIC) {
                    Spacer(Modifier.width(4.dp))
                    Badge("Classic", MaterialTheme.colorScheme.secondary)
                }
                if (device.isTrusted) {
                    Spacer(Modifier.width(4.dp))
                    Badge("Trusted", LevelLow)
                }
            }
            Text(
                "MAC: ${device.address}" + (device.companyName?.let { "  •  $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall
            )
            val ago = ((now - device.lastSeenMs) / 1000).coerceAtLeast(0)
            Text(
                "RSSI: ${device.rssi} dBm  •  ~${device.estimatedDistanceMeters} m  •  seen ${ago}s ago" +
                    (device.advIntervalMs?.let { "  •  every ~$it ms" } ?: ""),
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
