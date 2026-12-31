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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.RadioKind
import com.stpaulmesh.bluepulse.data.RssiPoint
import com.stpaulmesh.bluepulse.decoder.AdvertisingPacketDecoder
import com.stpaulmesh.bluepulse.decoder.GattValueDecoder
import com.stpaulmesh.bluepulse.decoder.hexToBytesOrNull
import com.stpaulmesh.bluepulse.domain.AssignedNumbers
import com.stpaulmesh.bluepulse.domain.roughDistance
import com.stpaulmesh.bluepulse.ui.theme.DotHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.MonoStyle
import com.stpaulmesh.bluepulse.ui.theme.TrackerAccent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    address: String,
    device: DeviceRecord?,
    rssiHistory: List<RssiPoint>,
    bondState: Int,
    onBack: () -> Unit,
    onTrustedChange: (Boolean) -> Unit,
    onFavoriteChange: (Boolean) -> Unit,
    onRename: (String?) -> Unit,
    onPair: () -> Unit,
    onFind: () -> Unit,
    onInspectGatt: () -> Unit,
    onPlaySound: () -> Unit = {},
    onConnectionHistory: () -> Unit = {},
    onMeshNodes: () -> Unit = {}
) {
    var lastKnown by remember { mutableStateOf(device) }
    if (device != null) lastKnown = device
    val d = lastKnown
    var renaming by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(d?.displayName ?: address) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { renaming = true }) { Icon(Icons.Filled.Edit, contentDescription = "Rename") }
                    if (d != null) {
                        IconButton(onClick = { onFavoriteChange(!d.isFavorite) }) {
                            Icon(
                                if (d.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = if (d.isFavorite) "Remove from favorites" else "Add to favorites",
                                tint = if (d.isFavorite) DotHigh else MaterialTheme.colorScheme.onSurface
                            )
                        }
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
                        d.battery?.let { b ->
                            Text(
                                "Battery: ${b.label.lowercase()}" + if (b.isLow) " (time for a new coin cell)" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        if (d.possibleFollower) {
                            Text(
                                "This tracker has stayed near you for a long time or across several places. If it isn't yours, use Find to locate it.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        if (d.isConnectable) {
                            OutlinedButton(onClick = onPlaySound, modifier = Modifier.padding(top = 6.dp)) { Text("Play sound on tracker") }
                            Text(
                                if (d.trackerType == com.stpaulmesh.bluepulse.domain.TrackerType.KEY_FINDER) {
                                    "Key finders beep for ${com.stpaulmesh.bluepulse.data.KeyFinders.RING_SECONDS} seconds."
                                } else "Most trackers only beep when they're away from their owner.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            d.sensor?.let { SensorCard(it, d.lastSeenMs) }

            if (d.isMeshtastic && d.isConnectable) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Meshtastic node", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
                        Text(
                            "See its battery and every node it knows. For your own node: you'll need its PIN, " +
                                "and the Meshtastic app has to be disconnected from it.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(onClick = onMeshNodes, modifier = Modifier.padding(top = 8.dp)) { Text("Read nodes") }
                    }
                }
            }

            Button(onClick = onFind, modifier = Modifier.fillMaxWidth()) {
                Text("Find this device (direction pointer)")
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(listOfNotNull("${d.rssi} dBm", roughDistance(d.estimatedDistanceMeters)).joinToString("  •  "), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    if (d.nickname != null && d.name != null) Text("Advertised name: ${d.name}")
                    Text("MAC: ${d.address}")
                    Text("Radio: ${d.kind.label}${d.classicType?.let { " — $it" } ?: ""}")
                    d.companyName?.let { Text("Maker: $it") }
                    Text("Advertised Tx power: ${d.txPower?.let { "$it dBm" } ?: "Not advertised"}")
                    d.advIntervalMs?.let { Text("Advertising interval: ≈ $it ms") }
                    Text("Connectable: ${if (d.isConnectable) "Yes" else "No"}")
                    Text("Times seen: ${d.seenCount}")
                    Text(
                        "Paired: " + when (bondState) {
                            BluetoothDevice.BOND_BONDED -> "Yes"
                            BluetoothDevice.BOND_BONDING -> "Pairing…"
                            else -> "No"
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    RssiChart(points = rssiHistory)
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).switchRow(d.isTrusted, onTrustedChange), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Trusted device", style = MaterialTheme.typography.titleSmall, color = if (d.isTrusted) LevelLow else MaterialTheme.colorScheme.onSurface)
                            Text("Trusted devices don't count toward interference", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = d.isTrusted, onCheckedChange = null)
                    }
                }
            }

            d.beacon?.let { beacon ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Beacon: ${beacon.kind}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
                        SelectionContainer {
                            Column {
                                beacon.summary().forEach { (k, v) -> Text("$k: $v", style = MonoStyle) }
                            }
                        }
                    }
                }
            }

            if (d.kind == RadioKind.LE) PacketDecoderCard(d.rawHex)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onInspectGatt, modifier = Modifier.weight(1f), enabled = d.isConnectable) {
                    Text(if (d.isConnectable) "Connect & GATT" else "Not connectable")
                }
                if (bondState != BluetoothDevice.BOND_BONDED) {
                    OutlinedButton(onClick = onPair, modifier = Modifier.weight(1f)) { Text("Pair") }
                } else {
                    OutlinedButton(onClick = onConnectionHistory, modifier = Modifier.weight(1f)) { Text("Connection history") }
                }
            }
        }
    }

    if (renaming) {
        var text by remember { mutableStateOf(d?.nickname ?: "") }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Name this device") },
            text = {
                Column {
                    Text("e.g. \"Car keys\" or \"Shack node\". Renaming also adds it to your favorites.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(1.dp))
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(text)
                    renaming = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    onRename(null)
                    renaming = false
                }) { Text("Clear name") }
            }
        )
    }
}

@Composable
private fun PacketDecoderCard(rawHex: String) {
    val parsed = remember(rawHex) { rawHex.hexToBytesOrNull()?.let { AdvertisingPacketDecoder().decode(it) } }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Packet Decoder", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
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
                    parsed.appearance?.let { Text("Appearance: ${GattValueDecoder.appearanceName(it)}", style = MonoStyle) }
                    val company = AssignedNumbers.company(parsed.manufacturerId)
                    Text(
                        "Company ID: ${parsed.manufacturerId?.let { "0x%04X".format(it) } ?: "None"}${company?.let { " ($it)" } ?: ""}",
                        style = MonoStyle
                    )
                    Text("Mfr payload: ${parsed.manufacturerDataHex ?: "None"}", style = MonoStyle)
                    Spacer(Modifier.height(6.dp))
                    Text("Service UUIDs:", style = MaterialTheme.typography.titleSmall)
                    if (parsed.allServiceUuids.isEmpty()) {
                        Text("  (none advertised)", style = MonoStyle)
                    } else {
                        parsed.allServiceUuids.forEach { u ->
                            Text("  • ${AssignedNumbers.label(AssignedNumbers.service(u), u)}", style = MonoStyle)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Raw:", style = MaterialTheme.typography.titleSmall)
                    Text(parsed.rawHex.chunked(2).joinToString(" "), style = MonoStyle)
                }
            }
        }
    }
}
