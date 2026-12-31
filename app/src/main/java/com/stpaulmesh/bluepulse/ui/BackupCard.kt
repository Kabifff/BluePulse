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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.BackupData
import com.stpaulmesh.bluepulse.data.ReadBackup
import java.text.DateFormat
import java.util.Date

/** Settings card: save a backup file, or restore one. [pending] is a file that was read and waits for a yes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupCard(
    busy: Boolean,
    pending: ReadBackup?,
    onSave: () -> Unit,
    onOpen: () -> Unit,
    onRestore: () -> Unit,
    onCancel: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Backup", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
            Text(
                "Save your settings, favorites and trackers to a file, to move them to another phone.",
                style = MaterialTheme.typography.bodyMedium
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSave, enabled = !busy) { Text("Save backup…") }
                OutlinedButton(onClick = onOpen, enabled = !busy) { Text("Restore…") }
            }
            Text(
                "The file isn't encrypted. It includes your safe places and where devices were last seen, so keep it somewhere private.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (pending != null) {
        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text("Restore this backup?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pending.createdMs > 0) {
                        Text("Saved " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(pending.createdMs)))
                    }
                    Text(backupContents(pending.data))
                    if (pending.skipped > 0) {
                        Text("${count(pending.skipped, "entry", "entries")} couldn't be read and will be left out.")
                    }
                    Text(
                        "Settings on this phone are replaced. Devices, trackers and places are added to the ones already here.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Only restore a file you saved yourself: trackers it marks as yours won't raise \"following you\" alerts.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = { TextButton(onClick = onRestore) { Text("Restore") } },
            dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } }
        )
    }
}

private fun count(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

/** Like "Settings, 3 favorites (1 marked as yours), 2 safe places". */
internal fun backupContents(d: BackupData): String = listOfNotNull(
    "settings".takeIf { d.settings.isNotEmpty() },
    d.favorites.size.takeIf { it > 0 }?.let { n ->
        val own = d.favorites.values.count { it.owned }
        count(n, "favorite", "favorites") + if (own > 0) " ($own marked as yours)" else ""
    },
    d.trusted.size.takeIf { it > 0 }?.let { count(it, "trusted device", "trusted devices") },
    d.safePlaces.size.takeIf { it > 0 }?.let { count(it, "safe place", "safe places") },
    d.trackerHistory.size.takeIf { it > 0 }?.let { count(it, "tracker", "trackers") + " in the history" },
    d.foundTags.size.takeIf { it > 0 }?.let { count(it, "found tracker", "found trackers") },
    d.macros.count { it.value.isNotEmpty() }.takeIf { it > 0 }?.let { count(it, "terminal macro", "terminal macros") },
    d.audioRules.size.takeIf { it > 0 }?.let { count(it, "volume rule", "volume rules") }
).joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "Nothing" }
