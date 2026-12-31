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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import com.stpaulmesh.bluepulse.data.Favorite
import com.stpaulmesh.bluepulse.data.TrackerHistoryEntry
import com.stpaulmesh.bluepulse.domain.DirectLinkPolicy
import com.stpaulmesh.bluepulse.domain.MakerApp
import com.stpaulmesh.bluepulse.domain.MakerApps
import com.stpaulmesh.bluepulse.domain.TrackerBattery
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.domain.roughDistance
import com.stpaulmesh.bluepulse.ui.theme.TrackerAccent
import java.text.DateFormat
import java.util.Date

/** Manual tracker scan + every tracker ever seen, saved on the phone. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrackersScreen(
    liveTrackers: List<DeviceRecord>,
    history: List<TrackerHistoryEntry>,
    isScanning: Boolean,
    onStartScanning: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onFind: (String) -> Unit,
    onRing: (String) -> Unit,
    onOpenMap: (Double, Double, String) -> Unit,
    onClearHistory: () -> Unit,
    bottomBar: @Composable () -> Unit,
    /** Saved devices; trackers marked [Favorite.owned] are listed under "My trackers". */
    favorites: Map<String, Favorite> = emptyMap(),
    /** Whether a device is connected to this phone right now (by the Tile app, say). */
    connectedToPhone: (String) -> Boolean = { false },
    onClaim: (address: String, nickname: String, type: TrackerType) -> Unit = { _, _, _ -> },
    onUnclaim: (String) -> Unit = {},
    /** The tracker makers' apps installed on this phone for a type (Tile, Find Hub, SmartThings…). */
    makerApps: (TrackerType) -> List<MakerApp> = { emptyList() },
    onOpenMakerApp: (MakerApp) -> Unit = {},
    /** Key finders Blue Pulse is connected to right now. */
    keyFindersConnected: Set<String> = emptySet(),
    onWatchChange: (address: String, watch: Boolean) -> Unit = { _, _ -> },
    /** Opens the NFC "found a tracker" screen; null on phones without NFC. */
    onOpenFoundTags: (() -> Unit)? = null,
    /** Signed in to Tile (GitHub build): your own Tiles ring straight from here. */
    canRingTiles: Boolean = false,
    /** Opens the report for a recorded tracker. */
    onReport: (String) -> Unit = {}
) {
    var confirmClear by remember { mutableStateOf(false) }
    var claiming by remember { mutableStateOf<DeviceRecord?>(null) }
    var unclaiming by remember { mutableStateOf<String?>(null) }
    val mine = favorites.filter { it.value.owned }.toList().sortedBy { (it.second.nickname ?: it.first).lowercase() }
    val others = liveTrackers.filter { favorites[it.address]?.owned != true }
    val closest = DirectLinkPolicy.closest(others.associate { it.address to it.rssi })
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
                    "Finds Apple Find My, Google Find Hub, Samsung SmartTag, Tile and key-finder tags. You're alerted when one stays near you for about " +
                        "10 minutes, or shows up at 3 different places (if Location is allowed). Everything stays on this phone.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (!isScanning) {
                item { Button(onClick = onStartScanning, modifier = Modifier.fillMaxWidth()) { Text("Scan for trackers now") } }
            }
            item { Text("My trackers (${mine.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading()) }
            if (mine.isEmpty()) {
                item {
                    Text(
                        "Add your own Tile (or other tracker) to find your wallet or keys with the arrow: hold it next to " +
                            "the phone, then tap \"This is mine\" on the tracker marked Closest below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(mine, key = { "mine-${it.first}" }) { (address, fav) ->
                val live = liveTrackers.firstOrNull { it.address == address }
                val type = TrackerType.entries.firstOrNull { it.name == fav.trackerType } ?: live?.trackerType ?: TrackerType.UNKNOWN_TRACKER
                val keyFinderLinked = address in keyFindersConnected
                val linked = keyFinderLinked || connectedToPhone(address)
                val battery = live?.battery ?: TrackerBattery.fromName(fav.battery)
                val apps = makerApps(type)
                Card(Modifier.animateItem().fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(fav.nickname ?: type.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            buildString {
                                append(type.label)
                                append(" • ")
                                append(
                                    when {
                                        live != null -> listOfNotNull("nearby now", "${live.rssi} dBm", roughDistance(live.estimatedDistanceMeters)).joinToString(", ")
                                        linked -> "connected to this phone"
                                        fav.lastSeenMs > 0 -> "last seen ${fmt.format(Date(fav.lastSeenMs))}"
                                        else -> "not seen yet"
                                    }
                                )
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        battery?.let { b ->
                            Text(
                                if (b.isLow) "Battery ${b.label.lowercase()}: replace its coin cell soon." else "Battery: ${b.label.lowercase()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (b.isLow) TrackerAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onFind(address) }) { Text("Find (arrow)") }
                            apps.forEach { app -> OutlinedButton(onClick = { onOpenMakerApp(app) }) { Text(app.label) } }
                            // A Tile rings with its key: from the Tile app, or from here after a Tile sign-in.
                            // A key finder always rings from here.
                            if (type == TrackerType.KEY_FINDER || (type == TrackerType.TILE && canRingTiles) ||
                                (live != null && apps.none { it.packageName == MakerApps.TILE })
                            ) {
                                OutlinedButton(onClick = { onRing(address) }) { Text("Ring") }
                            }
                            if (fav.lat != null && fav.lon != null) {
                                OutlinedButton(onClick = { onOpenMap(fav.lat, fav.lon, fav.nickname ?: type.label) }) { Text("Map") }
                            }
                            TextButton(onClick = { unclaiming = address }) { Text("Not mine") }
                        }
                        if (type == TrackerType.KEY_FINDER) {
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp).switchRow(fav.watch, { onWatchChange(address, it) }), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Beep when I walk away", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        when {
                                            !fav.watch -> "Stays connected while scanning: it beeps if the phone goes out of range, and its button rings this phone."
                                            keyFinderLinked -> "Connected. Press its button to ring this phone."
                                            isScanning -> "Waiting for it to come in range…"
                                            else -> "Connects when you start scanning."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(checked = fav.watch, onCheckedChange = null)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.padding(top = 8.dp))
                Text("Nearby right now (${others.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
            }
            if (others.isEmpty()) {
                item {
                    Text(
                        if (isScanning) "No trackers detected nearby." else "Not scanning.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(others, key = { "live-${it.address}" }) { d ->
                Card(
                    Modifier.animateItem().fillMaxWidth().clickable { onOpenDevice(d.address) },
                    colors = if (d.possibleFollower) CardDefaults.cardColors(containerColor = TrackerAccent.copy(alpha = 0.18f)) else CardDefaults.cardColors()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.trackerType.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (d.possibleFollower) Badge("Following you?", TrackerAccent)
                            else if (d.address == closest) Badge("Closest", MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            listOfNotNull(
                                d.address,
                                "${d.rssi} dBm",
                                roughDistance(d.estimatedDistanceMeters),
                                d.battery?.let { "battery ${it.label.lowercase()}" }
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall
                        )
                        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onFind(d.address) }) { Text("Find (arrow)") }
                            if (d.isConnectable || d.trackerType == TrackerType.TILE) {
                                OutlinedButton(onClick = { onRing(d.address) }) { Text("Ring") }
                            }
                            if (d.possibleFollower && history.any { it.address == d.address }) {
                                OutlinedButton(onClick = { onReport(d.address) }) { Text("Report") }
                            }
                            TextButton(onClick = { claiming = d }) { Text("This is mine") }
                        }
                    }
                }
            }

            if (onOpenFoundTags != null) {
                item {
                    OutlinedButton(onClick = onOpenFoundTags, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text("Found a tracker? Tap it with your phone (NFC)")
                    }
                }
            }
            item {
                Spacer(Modifier.padding(top = 8.dp))
                Text("History (${history.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
            }
            if (history.isEmpty()) {
                item { Text("No trackers recorded yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(history, key = { "hist-${it.address}" }) { e ->
                Card(Modifier.animateItem().fillMaxWidth()) {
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
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            e.places.takeLast(3).forEachIndexed { i, p ->
                                OutlinedButton(onClick = { onOpenMap(p.lat, p.lon, "${e.type.label} sighting") }) {
                                    Text("Place ${e.places.size - minOf(3, e.places.size) + i + 1}")
                                }
                            }
                            if (favorites[e.address]?.owned != true) TextButton(onClick = { onReport(e.address) }) { Text("Report") }
                        }
                    }
                }
            }
        }
    }

    claiming?.let { d ->
        ClaimTrackerDialog(
            device = d,
            isClosest = d.address == closest,
            onDismiss = { claiming = null },
            onSave = { name -> onClaim(d.address, name, d.trackerType); claiming = null }
        )
    }

    unclaiming?.let { address ->
        AlertDialog(
            onDismissRequest = { unclaiming = null },
            title = { Text("Remove from My trackers?") },
            text = { Text("It stays in your favorites, and Blue Pulse will check it for \"following you\" again like any other tracker.") },
            confirmButton = { TextButton(onClick = { onUnclaim(address); unclaiming = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { unclaiming = null }) { Text("Cancel") } }
        )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClaimTrackerDialog(device: DeviceRecord, isClosest: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(device.nickname.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("This ${device.trackerType.label} is mine") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (isClosest) "This is the closest tracker (${device.rssi} dBm), so it's probably the one in your hand."
                    else "Not sure it's yours? Hold your tracker against the phone: yours is the one marked Closest, " +
                        "with the strongest signal (${device.rssi} dBm for this one).",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, label = { Text("What is it on?") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Wallet", "Keys", "Bag", "Car", "Bike").forEach { s ->
                        OutlinedButton(onClick = { name = s }) { Text(s) }
                    }
                }
                Text(
                    "Blue Pulse will list it under My trackers, point you to it with the arrow, remember where it was last " +
                        "seen, and won't warn you that it's following you.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
