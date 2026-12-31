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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.NfcStatus
import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.domain.FoundTagLinks
import java.text.DateFormat
import java.util.Date

/**
 * Found a tracker? An NFC tap reads the link stored in it (an AirTag's opens Apple's page with
 * its serial number) and saves it with the time and place, so there's a record to keep or give
 * to the police. Reading happens while this screen is open.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FoundTagScreen(
    tags: List<FoundTag>,
    nfc: NfcStatus,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    onOpenMap: (Double, Double, String) -> Unit,
    onSetNote: (timeMs: Long, note: String) -> Unit,
    onDelete: (timeMs: Long) -> Unit,
    onOpenNfcSettings: () -> Unit
) {
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    var editing by remember { mutableStateOf<FoundTag?>(null) }
    var deleting by remember { mutableStateOf<FoundTag?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Found a tracker") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        when (nfc) {
                            NfcStatus.ON -> {
                                Text("Ready: tap the tracker", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Hold the top of the phone's back against the white side of an AirTag (or the NFC spot " +
                                        "on another tag) and keep still for a second. Blue Pulse saves its link with the time and place.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            NfcStatus.OFF -> {
                                Text("NFC is off", style = MaterialTheme.typography.titleMedium)
                                Text("Turn on NFC to read a tracker by tapping it.", style = MaterialTheme.typography.bodyMedium)
                                Button(onClick = onOpenNfcSettings) { Text("Open NFC settings") }
                            }
                            NfcStatus.NONE -> {
                                Text("This phone doesn't have NFC", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "You can still find the serial number printed under an AirTag's battery cover, or ask " +
                                        "someone with an NFC phone to tap it.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        Text(
                            "Only tags in lost mode show their owner's contact details. If a tracker you don't own is " +
                                "following you, keep the record and the serial number: the police can use them to find the owner.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item { Text("Saved (${tags.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading().padding(top = 8.dp)) }
            if (tags.isEmpty()) {
                item {
                    Text(
                        "Nothing saved yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(tags, key = { it.timeMs }) { t ->
                val maker = FoundTagLinks.maker(t.url)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(maker, style = MaterialTheme.typography.titleSmall)
                        Text(fmt.format(Date(t.timeMs)), style = MaterialTheme.typography.bodySmall)
                        Text(
                            if (t.note.isNotEmpty()) "Serial / note: ${t.note}" else "No serial number noted yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (t.note.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            t.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (FoundTagLinks.isWebLink(t.url)) {
                            Text(FoundTagLinks.whatThePageShows(t.url), style = MaterialTheme.typography.bodySmall)
                        }
                        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (FoundTagLinks.isWebLink(t.url)) Button(onClick = { onOpenPage(t.url) }) { Text("Open page") }
                            OutlinedButton(onClick = { editing = t }) { Text(if (t.note.isEmpty()) "Add serial number" else "Edit note") }
                            if (t.lat != null && t.lon != null) {
                                OutlinedButton(onClick = { onOpenMap(t.lat, t.lon, "$maker found here") }) { Text("Map") }
                            }
                            TextButton(onClick = { deleting = t }) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }

    editing?.let { t ->
        var note by remember(t.timeMs) { mutableStateOf(t.note) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Serial number or note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Open the page, then type the serial number it shows here so it stays with this record.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(value = note, onValueChange = { note = it.take(120) }, singleLine = true, label = { Text("Serial number") })
                }
            },
            confirmButton = { TextButton(onClick = { onSetNote(t.timeMs, note); editing = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }

    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this record?") },
            text = { Text("The saved link, time, place and note are deleted from this phone.") },
            confirmButton = { TextButton(onClick = { onDelete(t.timeMs); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}
