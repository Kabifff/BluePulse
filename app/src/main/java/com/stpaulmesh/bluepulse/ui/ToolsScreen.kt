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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** The Tools tab: device manager, connection history, keyboard/mouse, serial, file sending and chip info. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(
    onOpenDeviceManager: () -> Unit,
    onOpenBeacon: () -> Unit,
    onOpenConnectionHistory: () -> Unit,
    onOpenHidRemote: () -> Unit,
    onOpenClassicTerminal: () -> Unit,
    onOpenAdapterInfo: () -> Unit,
    onSendFile: () -> Unit,
    onShareApp: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    bottomBar: @Composable () -> Unit,
    /** More tools, listed first. */
    extraTools: List<ToolEntry> = emptyList()
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Tools") }) },
        bottomBar = bottomBar
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            extraTools.forEach { ToolCard(it.icon, it.title, it.subtitle, it.onClick) }
            ToolCard(Icons.AutoMirrored.Filled.List, "Paired devices & audio",
                "Battery, connection, codec, connect / disconnect, unpair, and a saved volume per device", onOpenDeviceManager)
            ToolCard(Icons.Filled.DateRange, "Connection history",
                "When and where each device last connected or dropped off — find lost earbuds", onOpenConnectionHistory)
            ToolCard(Icons.Filled.Edit, "Keyboard, touchpad & media remote",
                "Use the phone as a Bluetooth keyboard, mouse, presenter or media remote", onOpenHidRemote)
            ToolCard(Icons.Filled.Place, "Beacons & virtual peripheral",
                "Broadcast an iBeacon, Eddystone or custom advertisement from this phone", onOpenBeacon)
            ToolCard(Icons.Filled.Build, "Classic serial terminal (SPP)",
                "Talk to HC-05/HC-06, ESP32, OBD-II and other classic serial modules", onOpenClassicTerminal)
            ToolCard(Icons.AutoMirrored.Filled.Send, "Send a file over Bluetooth",
                "Pick any file and beam it to a nearby phone or computer", onSendFile)
            ToolCard(Icons.Filled.Share, "Share Blue Pulse over Bluetooth",
                "Send this app's installer to another Android phone, no internet needed", onShareApp)
            ToolCard(Icons.Filled.Face, "Make this phone discoverable",
                "Let other devices find this phone for 2 minutes", onMakeDiscoverable)
            ToolCard(Icons.Filled.Info, "Bluetooth chip info",
                "Bluetooth 5 features, LE Audio, advertising limits and more", onOpenAdapterInfo)
        }
    }
}

/** One entry in the Tools list. */
data class ToolEntry(val icon: ImageVector, val title: String, val subtitle: String, val onClick: () -> Unit)

@Composable
private fun ToolCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
