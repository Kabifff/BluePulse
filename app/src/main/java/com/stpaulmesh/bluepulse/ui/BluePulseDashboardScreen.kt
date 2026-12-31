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

import com.stpaulmesh.bluepulse.domain.SteadySignal
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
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
import com.stpaulmesh.bluepulse.domain.DeviceCategory
import com.stpaulmesh.bluepulse.domain.InterferenceLevel
import com.stpaulmesh.bluepulse.domain.InterferenceReport
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.domain.roughDistance
import com.stpaulmesh.bluepulse.domain.shortAgo
import com.stpaulmesh.bluepulse.domain.shortMaker
import com.stpaulmesh.bluepulse.ui.theme.DotHigh
import com.stpaulmesh.bluepulse.ui.theme.DotLow
import com.stpaulmesh.bluepulse.ui.theme.DotMedium
import com.stpaulmesh.bluepulse.ui.theme.DotSevere
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.StopRed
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
    onOpenInterference: () -> Unit = {},
    /** The device open beside the list, on a wide screen. */
    selected: String? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("") }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    var onlyTrackers by rememberSaveable { mutableStateOf(false) }
    var onlyBeacons by rememberSaveable { mutableStateOf(false) }
    var onlySensors by rememberSaveable { mutableStateOf(false) }
    var onlyMesh by rememberSaveable { mutableStateOf(false) }
    var onlyConnectable by rememberSaveable { mutableStateOf(false) }
    var onlyNamed by rememberSaveable { mutableStateOf(false) }
    var hideTrusted by rememberSaveable { mutableStateOf(false) }
    var minRssi by rememberSaveable { mutableFloatStateOf(-100f) }
    var sort by rememberSaveable { mutableStateOf(SortOrder.SIGNAL) }
    var menuOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }

    val steady = remember { SteadySignal() }
    val rank = steady.update(state.devices.associate { it.address to it.rssi })
    val query = filter.trim().lowercase()
    val shown = state.devices.filter {
        (query.isEmpty() || it.displayName.lowercase().contains(query) || it.address.lowercase().contains(query) ||
            (it.companyName?.lowercase()?.contains(query) ?: false)) &&
            it.rssi >= minRssi &&
            (!onlyFavorites || it.isFavorite) &&
            (!onlyTrackers || it.trackerType.isTracker) &&
            (!onlyBeacons || it.beacon != null) &&
            (!onlySensors || it.sensor != null) &&
            (!onlyMesh || it.isMeshtastic) &&
            (!onlyConnectable || it.isConnectable) &&
            (!onlyNamed || it.name != null || it.nickname != null) &&
            (!hideTrusted || !it.isTrusted)
    }.let { list ->
        when (sort) {
            SortOrder.SIGNAL -> list.sortedWith(compareByDescending<DeviceRecord> { rank.getValue(it.address) }.thenBy { it.address })
            SortOrder.NAME -> list.sortedBy { it.displayName.lowercase() }
            SortOrder.LAST_SEEN -> list.sortedByDescending { it.lastSeenMs }
            SortOrder.FIRST_SEEN -> list.sortedBy { it.firstSeenMs }
        }
    }.sortedByDescending { it.isFavorite } // favorites always first
    val activeFilters = listOf(onlyFavorites, onlyTrackers, onlyBeacons, onlySensors, onlyMesh, onlyConnectable, onlyNamed, hideTrusted).count { it } +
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
            state.error?.let { err ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(err, modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }

            item {
                StatusStrip(
                    report = state.interferenceReport,
                    scanning = state.isScanning,
                    onStart = onStartScanning,
                    onStop = viewModel::stopScanning,
                    onOpenInterference = onOpenInterference
                )
            }

            if (state.followerAlerts.isNotEmpty()) {
                item { FollowerCard(state.followerAlerts, onOpenDevice) }
            }

            item {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text("Search name, MAC or maker") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Devices (${shown.size}${if (shown.size != state.devices.size) " of ${state.devices.size}" else ""})" +
                            if (state.classicScanning) " • classic scan running" else "",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).asHeading()
                    )
                    TextButton(onClick = { showFilters = !showFilters }) {
                        Text(if (showFilters) "Hide filters" else "Filters${if (activeFilters > 0) " ($activeFilters)" else ""}")
                    }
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
                            FilterChip(onlySensors, { onlySensors = !onlySensors }, label = { Text("Sensors") })
                            FilterChip(onlyMesh, { onlyMesh = !onlyMesh }, label = { Text("Meshtastic") })
                            FilterChip(onlyConnectable, { onlyConnectable = !onlyConnectable }, label = { Text("Connectable") })
                            FilterChip(onlyNamed, { onlyNamed = !onlyNamed }, label = { Text("Has a name") })
                            FilterChip(hideTrusted, { hideTrusted = !hideTrusted }, label = { Text("Hide trusted") })
                        }
                        Text("Minimum signal: ${minRssi.roundToInt()} dBm", style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = minRssi, onValueChange = { minRssi = it }, valueRange = -100f..-30f,
                            modifier = Modifier.semantics { contentDescription = "Minimum signal"; stateDescription = "${minRssi.roundToInt()} dBm" }
                        )
                    }
                }
            }

            if (shown.isEmpty()) {
                item {
                    Text(
                        when {
                            state.devices.isNotEmpty() -> "No devices match your filters."
                            state.isScanning -> "Listening… devices appear as they advertise."
                            else -> "Tap Start to scan the 2.4 GHz band for Bluetooth LE devices."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }

            items(shown, key = { it.address }) { device ->
                DeviceRow(device, now, Modifier.animateItem(), device.address == selected) { onOpenDevice(device.address) }
            }
        }
    }
}

/** For the dot beside a level's name. */
fun levelDot(level: InterferenceLevel): Color = when (level) {
    InterferenceLevel.LOW -> DotLow
    InterferenceLevel.MEDIUM -> DotMedium
    InterferenceLevel.HIGH -> DotHigh
    InterferenceLevel.SEVERE -> DotSevere
}

/** The scan's state on one line with its Start / Stop button. Tap it for the numbers and the advice. */
@Composable
private fun StatusStrip(
    report: InterferenceReport?,
    scanning: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenInterference: () -> Unit
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val shown = report?.takeIf { scanning || it.deviceCount > 0 }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f)
                        .then(
                            if (shown == null) Modifier
                            else Modifier.clickable(onClickLabel = if (open) "Hide details" else "Show details") { open = !open }
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = shown?.let { levelDot(it.level) } ?: MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(12.dp),
                        shape = CircleShape
                    ) {}
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            shown?.let { "Status: ${it.level}" } ?: if (scanning) "Listening…" else "Not scanning",
                            style = MaterialTheme.typography.titleMedium
                        )
                        shown?.let {
                            Text(
                                "${it.deviceCount} active device${if (it.deviceCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (shown != null) {
                        Icon(
                            if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = if (scanning) onStop else onStart,
                    colors = if (scanning) {
                        ButtonDefaults.buttonColors(containerColor = StopRed, contentColor = Color.White)
                    } else ButtonDefaults.buttonColors()
                ) {
                    Text(if (scanning) "Stop" else "Start")
                }
            }
            if (open && shown != null) {
                Text(shown.recommendedAction, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                Text(
                    "Mean RSSI ${"%.1f".format(shown.averageRssi)} dBm  •  variance ${"%.1f".format(shown.variance)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
                TextButton(onClick = onOpenInterference, contentPadding = PaddingValues(0.dp)) {
                    Text("What's causing it, and how to fix it →")
                }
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
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = TrackerAccent)
                Spacer(Modifier.width(8.dp))
                Text("Possible tracker following you", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.asHeading())
            }
            alerts.forEach { a ->
                val minutes = (a.lastSeenMs - a.firstSeenMs) / 60_000
                Text(
                    "${a.type.label} (…${a.deviceAddress.takeLast(5)}), near you for $minutes min" +
                        if (a.distinctPlaces >= 2) " at ${a.distinctPlaces} places" else "",
                    style = MaterialTheme.typography.bodyMedium,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeviceRow(device: DeviceRecord, now: Long, modifier: Modifier = Modifier, selected: Boolean = false, onClick: () -> Unit) {
    val unnamed = device.nickname.isNullOrBlank() && device.name.isNullOrBlank()
    val isTracker = device.trackerType.isTracker
    val category = remember(device.trackerType, device.beacon != null, device.classicType, device.name, device.sensor != null, device.isMeshtastic) {
        DeviceCategory.of(device.trackerType, device.beacon != null, device.classicType, device.name, device.sensor != null, device.isMeshtastic)
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open", onClick = onClick)
            .then(if (selected) Modifier.semantics { this.selected = true } else Modifier),
        colors = if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            DeviceIcon(category)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (device.isFavorite) {
                        Icon(Icons.Filled.Favorite, contentDescription = "Favorite", tint = DotHigh, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        // A tracker without a name goes by its type, which says more than "Unknown Node".
                        text = if (unnamed && isTracker) device.trackerType.label else device.displayName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val fahrenheit = usesFahrenheit()
                device.sensor?.headline(fahrenheit)?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                Text(
                    listOfNotNull(
                        // Nothing else tells two unnamed devices apart.
                        if (unnamed) device.address else null,
                        device.companyName?.let(::shortMaker).takeUnless { unnamed && (isTracker || device.sensor?.brand != null) },
                        roughDistance(device.estimatedDistanceMeters),
                        shortAgo(now - device.lastSeenMs)
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val beacon = device.beacon
                val classic = device.kind == RadioKind.CLASSIC
                val locked = device.sensor?.let { it.encrypted && it.values.isEmpty() } == true
                if (device.possibleFollower || (isTracker && !unnamed) || beacon != null || classic || device.isTrusted || locked || device.isMeshtastic) {
                    FlowRow(
                        Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (device.possibleFollower) Badge("Following you?", TrackerAccent)
                        if (isTracker && !unnamed) Badge(device.trackerType.label, TrackerAccent)
                        if (beacon != null) Badge(beacon.kind, MaterialTheme.colorScheme.tertiary)
                        if (device.isMeshtastic) Badge("Meshtastic", MaterialTheme.colorScheme.primary)
                        if (locked) Badge("Encrypted sensor", MaterialTheme.colorScheme.secondary)
                        if (classic) Badge("Classic", MaterialTheme.colorScheme.secondary)
                        if (device.isTrusted) Badge("Trusted", LevelLow)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                SignalBars(device.rssi)
                Text(
                    "${device.rssi} dBm",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

/** How strongly a [Badge] tints the card behind its text. */
internal const val BADGE_TINT = 0.16f

@Composable
fun Badge(text: String, color: Color, large: Boolean = false) {
    Surface(color = color.copy(alpha = BADGE_TINT), shape = RoundedCornerShape(50)) {
        Text(
            text,
            color = color,
            style = if (large) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
            modifier = if (large) Modifier.padding(horizontal = 12.dp, vertical = 6.dp) else Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
