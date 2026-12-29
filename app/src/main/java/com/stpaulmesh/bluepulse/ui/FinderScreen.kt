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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.Favorite
import com.stpaulmesh.bluepulse.data.LinkState
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.domain.AdvancedInterferenceAnalyzer
import com.stpaulmesh.bluepulse.domain.DirectLinkPolicy
import com.stpaulmesh.bluepulse.domain.HandoffCandidate
import com.stpaulmesh.bluepulse.domain.TrackerHandoff
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.domain.roughDistance
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

@Composable
fun FinderScreen(
    address: String,
    device: DeviceRecord?,
    favorite: Favorite?,
    isScanning: Boolean,
    onStartScanning: () -> Unit,
    onBack: () -> Unit,
    playTone: (Int) -> Unit,
    stopTone: () -> Unit,
    onOpenMap: (Double, Double, String) -> Unit,
    /** Everything the scanner hears, so the finder can follow a tracker that changes its address. */
    devices: List<DeviceRecord> = emptyList(),
    /** Asks a tracker to play a sound; null when [device] isn't a tracker. */
    onRing: (() -> Unit)? = null,
    onFollowNewAddress: (String) -> Unit = {},
    /** Reading the signal over a direct connection when advertisements stop (saved devices only). */
    linkState: LinkState = LinkState.OFF,
    isConnectedToPhone: () -> Boolean = { false },
    onStartLink: () -> Unit = {},
    onStopLink: () -> Unit = {},
    /** Opens the Tile app to ring your own Tile; null when it isn't installed. */
    onOpenTileApp: (() -> Unit)? = null,
    /** Signed in to Tile (GitHub build), so [onRing] rings your own Tile with its key. */
    tileKeySaved: Boolean = false
) {
    val analyzer = remember { AdvancedInterferenceAnalyzer() }

    val finder = rememberSignalFinder(
        key = address,
        samples = ScanManager.samples,
        initialHistory = { ScanManager.rssiHistory(address) },
        initialRssi = device?.rssi,
        playTone = playTone,
        stopTone = stopTone,
        heardMs = device?.lastSeenMs ?: System.currentTimeMillis()
    )
    var handoffNote by remember { mutableStateOf<String?>(null) }
    // The tracker type outlives the old address's record, which the scanner forgets after a minute.
    var trackerType by remember {
        mutableStateOf(
            device?.trackerType?.takeIf { it.isTracker }
                ?: TrackerType.entries.firstOrNull { it.name == favorite?.trackerType }
                ?: device?.trackerType ?: TrackerType.STANDARD_BLE
        )
    }
    val owned = favorite?.owned == true
    LaunchedEffect(device?.trackerType) { device?.trackerType?.let { if (it.isTracker) trackerType = it } }
    val latestDevices by rememberUpdatedState(devices)
    val latestAddress by rememberUpdatedState(address)
    val latestFollow by rememberUpdatedState(onFollowNewAddress)

    // Saved devices: when advertisements stop (a Tile connected to the Tile app often goes quiet),
    // read the signal over a direct connection instead. Disconnects when the finder closes.
    val latestScanning by rememberUpdatedState(isScanning)
    val latestConnected by rememberUpdatedState(isConnectedToPhone)
    val latestStartLink by rememberUpdatedState(onStartLink)
    val latestStopLink by rememberUpdatedState(onStopLink)
    DisposableEffect(address) { onDispose { latestStopLink() } }
    LaunchedEffect(address, favorite != null) {
        if (favorite == null) return@LaunchedEffect
        var linkOn = false
        while (true) {
            if (!linkOn && DirectLinkPolicy.shouldConnect(
                    isSaved = true,
                    connectedToPhone = latestConnected(),
                    silentForMs = System.currentTimeMillis() - finder.lastHeardMs,
                    isScanning = latestScanning
                )
            ) {
                latestStartLink()
                linkOn = true
            }
            delay(1_000)
        }
    }
    // Follow a tracker that switches to a new Bluetooth address. Not for key finders or your own
    // Tile: they keep their address, so a "new" one would be someone else's.
    LaunchedEffect(trackerType, owned) {
        if (!trackerType.isTracker || trackerType == TrackerType.KEY_FINDER || (owned && trackerType == TrackerType.TILE)) return@LaunchedEffect
        while (true) {
            delay(1_000)
            val now = System.currentTimeMillis()
            val next = TrackerHandoff.findNewAddress(
                targetAddress = latestAddress,
                targetType = trackerType,
                targetLastHeardMs = finder.lastHeardMs,
                targetLastRssi = finder.latestRssi ?: -80,
                devices = latestDevices.map { HandoffCandidate(it.address, it.trackerType, it.firstSeenMs, it.lastSeenMs, it.rssi) },
                nowMs = now
            )
            if (next != null) {
                handoffNote = "The tracker changed its Bluetooth address (trackers do this for privacy). Now following $next."
                finder.lastHeardMs = now
                latestFollow(next)
            }
        }
    }
    FinderScaffold("Find ${favorite?.nickname ?: device?.displayName ?: address}", onBack) {
        if (!isScanning) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Scanning is off.", Modifier.weight(1f))
                    Button(onClick = onStartScanning) { Text("Start Monitor") }
                }
            }
        }

        if (trackerType.isTracker) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(trackerType.label, style = MaterialTheme.typography.titleMedium)
                    val silentFor = (finder.nowMs - finder.lastHeardMs) / 1000
                    if (silentFor >= 5) {
                        Text(
                            "Not heard for $silentFor s — it may be out of range or changing its address.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LevelHigh
                        )
                    }
                    handoffNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                    if (owned && trackerType == TrackerType.TILE && tileKeySaved && onRing != null) {
                        Button(onClick = onRing, modifier = Modifier.padding(top = 8.dp)) { Text("Ring Tile") }
                        Text(
                            "Rings with your Tile account's key for ${com.stpaulmesh.bluepulse.tile.TILE_RING_SECONDS} seconds. " +
                                "The arrow and the beeps keep working while it rings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (owned && trackerType == TrackerType.TILE && onOpenTileApp != null) {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onOpenTileApp) { Text("Ring in Tile app") }
                            if (onRing != null) OutlinedButton(onClick = onRing) { Text("Try ring here") }
                        }
                        Text(
                            "Your Tile rings from the Tile app, which holds its key. Ring it there, then come back: " +
                                "the arrow and the beeps keep working while it rings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (onRing != null) {
                        Button(onClick = onRing, modifier = Modifier.padding(top = 8.dp)) { Text("Ring tracker") }
                        Text(
                            ringHint(trackerType),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (favorite != null && linkState != LinkState.OFF) {
            Text(
                when (linkState) {
                    LinkState.CONNECTING -> "Not heard lately: connecting directly to read its signal…"
                    LinkState.CONNECTED -> "Signal read over a direct connection (it stopped advertising, maybe because the Tile app is connected to it)."
                    else -> "Couldn't connect directly. It may be out of range; Blue Pulse keeps trying while this screen is open."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (linkState == LinkState.UNAVAILABLE) LevelHigh else MaterialTheme.colorScheme.primary
            )
        }

        SignalFinderCards(finder) { roughDistance(analyzer.calculateDistance(it))?.let { d -> "Roughly: $d" } ?: "Distance unknown" }

        if (favorite != null && favorite.lat != null && favorite.lon != null) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Last seen location", style = MaterialTheme.typography.titleSmall)
                        Text(
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(favorite.lastSeenMs)),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedButton(onClick = {
                        onOpenMap(favorite.lat, favorite.lon, favorite.nickname ?: device?.displayName ?: address)
                    }) { Text("Open map") }
                }
            }
        }
    }
}

private fun ringHint(type: TrackerType): String = when (type) {
    TrackerType.TILE ->
        "Tiles only ring for their owner's Tile account. Blue Pulse sends the industry \"play sound\" command, " +
            "which some trackers accept. If yours stays quiet, follow the arrow and the audio finder. " +
            "If it's your own Tile, you can also ring it from the Tile app."
    TrackerType.KEY_FINDER ->
        "Key finders ring when asked over Bluetooth, unless another phone is connected to it. It rings for ${com.stpaulmesh.bluepulse.data.KeyFinders.RING_SECONDS} seconds."
    else -> "Most trackers only ring when they're away from their owner. If it stays quiet, follow the arrow."
}
