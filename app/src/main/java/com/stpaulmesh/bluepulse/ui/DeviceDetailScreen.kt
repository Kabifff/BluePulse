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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.decoder.AdvertisingPacketDecoder
import com.stpaulmesh.bluepulse.decoder.hexToBytesOrNull
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.MonoStyle
import com.stpaulmesh.bluepulse.ui.theme.TrackerAccent
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    address: String,
    device: DeviceRecord?,
    onBack: () -> Unit,
    onTrustedChange: (Boolean) -> Unit,
    onInspectGatt: () -> Unit,
    playTone: (Int) -> Unit,
    stopTone: () -> Unit
) {
    // Keep showing the last known data if the device briefly drops out of the table.
    var lastKnown by remember { mutableStateOf(device) }
    if (device != null) lastKnown = device
    val d = lastKnown

    var audioOn by rememberSaveable { mutableStateOf(false) }
    val currentRssi by rememberUpdatedState(d?.rssi)
    val stale = device == null

    LaunchedEffect(audioOn) {
        while (audioOn) {
            currentRssi?.let(playTone)
            delay(700)
        }
    }
    DisposableEffect(Unit) { onDispose { stopTone() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(d?.displayName ?: address) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (d == null) {
                Text("This device hasn't been seen in the last minute.")
                return@Column
            }

            if (d.trackerType.isTracker) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Badge(d.trackerType.label, TrackerAccent)
                        if (d.possibleFollower) {
                            Text(
                                "This tracker has stayed near you for a long time. If it isn't yours, use the radar and audio finder to locate it.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }

            DeviceProximityRadar(rssi = d.rssi)
            if (stale) {
                Text(
                    "Signal lost — showing the last reading.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("MAC: ${d.address}")
                    Text("Estimated distance: ~${d.estimatedDistanceMeters} m")
                    Text("Advertised Tx power: ${d.txPower?.let { "$it dBm" } ?: "Not advertised"}")
                    Text("Connectable: ${if (d.isConnectable) "Yes" else "No"}")
                    Text("Times seen: ${d.seenCount}")
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Audio radar", style = MaterialTheme.typography.titleSmall)
                            Text("Beeps higher as you get closer", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = audioOn, onCheckedChange = { audioOn = it; if (!it) stopTone() })
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Trusted device", style = MaterialTheme.typography.titleSmall, color = if (d.isTrusted) LevelLow else MaterialTheme.colorScheme.onSurface)
                            Text("Trusted devices don't count toward interference", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = d.isTrusted, onCheckedChange = onTrustedChange)
                    }
                }
            }

            PacketDecoderCard(d.rawHex)

            Button(onClick = onInspectGatt, modifier = Modifier.fillMaxWidth(), enabled = d.isConnectable) {
                Text(if (d.isConnectable) "Connect & Discover GATT" else "Not connectable (broadcast only)")
            }
        }
    }
}

@Composable
private fun PacketDecoderCard(rawHex: String) {
    val parsed = remember(rawHex) { rawHex.hexToBytesOrNull()?.let { AdvertisingPacketDecoder().decode(it) } }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Packet Decoder", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            if (parsed == null) {
                Text("No raw advertisement captured.")
                return@Column
            }
            SelectionContainer {
                Column {
                    Text("Flags: ${parsed.flags?.let { "0x%02X".format(it) } ?: "None"}", style = MonoStyle)
                    Text("Local name: ${parsed.localName ?: "None"}", style = MonoStyle)
                    Text("Tx power: ${parsed.txPowerLevel?.let { "$it dBm" } ?: "Not advertised"}", style = MonoStyle)
                    Text("Company ID: ${parsed.manufacturerId?.let { "0x%04X".format(it) } ?: "None"}", style = MonoStyle)
                    Text("Mfr payload: ${parsed.manufacturerDataHex ?: "None"}", style = MonoStyle)
                    Spacer(Modifier.height(6.dp))
                    Text("Service UUIDs:", style = MaterialTheme.typography.titleSmall)
                    if (parsed.allServiceUuids.isEmpty()) {
                        Text("  (none advertised)", style = MonoStyle)
                    } else {
                        parsed.allServiceUuids.forEach { Text("  • $it", style = MonoStyle) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Raw:", style = MaterialTheme.typography.titleSmall)
                    Text(parsed.rawHex.chunked(2).joinToString(" "), style = MonoStyle)
                }
            }
        }
    }
}
