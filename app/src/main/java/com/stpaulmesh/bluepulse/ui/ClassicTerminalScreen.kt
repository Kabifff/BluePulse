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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.data.ClassicSerialRepository
import com.stpaulmesh.bluepulse.data.Macro
import com.stpaulmesh.bluepulse.data.PairedDeviceInfo
import com.stpaulmesh.bluepulse.data.SerialState

/** Pick a paired classic device to open an SPP serial session with. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClassicDevicePicker(
    devices: List<PairedDeviceInfo>,
    onPick: (String) -> Unit,
    onBack: () -> Unit,
    onOpenBluetoothSettings: () -> Unit
) {
    val classic = devices.filter { it.type != "Bluetooth LE" }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Classic serial (SPP)") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    "Pair the module in Android's Bluetooth settings first (the PIN is often 1234 or 0000), then pick it here. " +
                        "For BLE modules such as HM-10, use Scan › device › Connect & GATT › Terminal instead.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            item { OutlinedButton(onClick = onOpenBluetoothSettings) { Text("Open Bluetooth settings") } }
            if (classic.isEmpty()) item { Text("No paired classic devices yet.") }
            items(classic, key = { it.address }) { d ->
                Card(Modifier.fillMaxWidth().clickable { onPick(d.address) }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(d.name, style = MaterialTheme.typography.titleSmall)
                        Text("${d.address} • ${d.category}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/** SPP terminal session for one device. */
@Composable
fun ClassicTerminalScreen(
    repo: ClassicSerialRepository,
    address: String,
    name: String,
    macros: List<Macro>,
    onEditMacro: (Int, Macro?) -> Unit,
    onShareLog: (String) -> Unit,
    onBack: () -> Unit
) {
    val state by repo.state.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(address) { repo.connect(address) }
    SerialTerminalScreen(
        title = "SPP — $name",
        status = state.label,
        ready = state == SerialState.CONNECTED,
        buffer = repo.buffer,
        macros = macros,
        onEditMacro = onEditMacro,
        onSend = { repo.send(it) },
        onShareLog = onShareLog,
        onBack = onBack,
        extraActions = {
            if (state == SerialState.FAILED || state == SerialState.CLOSED) {
                IconButton(onClick = { repo.connect(address) }) { Icon(Icons.Filled.Refresh, contentDescription = "Reconnect") }
            }
        }
    )
}
