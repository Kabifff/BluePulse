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

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.TrackerHistoryEntry
import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.export.ReportChoice
import com.stpaulmesh.bluepulse.export.ReportPdf
import java.text.DateFormat
import java.util.Date

/** Pick what goes in a tracker report, look it over, then save or share it as a PDF. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackerReportScreen(
    /** The tracker the report was opened from. */
    address: String,
    /** The recorded trackers that aren't the user's own. */
    history: List<TrackerHistoryEntry>,
    foundTags: List<FoundTag>,
    hasSafePlaces: Boolean,
    makeReport: suspend (ReportChoice, List<TrackerHistoryEntry>) -> ReportPdf,
    onSave: (Uri, ReportChoice, List<TrackerHistoryEntry>) -> Unit,
    onShare: (ReportChoice, List<TrackerHistoryEntry>) -> Unit,
    onNoPicker: () -> Unit,
    onBack: () -> Unit
) {
    var picked by rememberSaveable { mutableStateOf(listOf(address)) }
    var pickedTags by rememberSaveable { mutableStateOf(listOf<Long>()) }
    var notes by rememberSaveable { mutableStateOf("") }
    var hideSafe by rememberSaveable { mutableStateOf(true) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val created by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    val choice = ReportChoice(picked.toSet(), pickedTags.toSet(), notes, hideSafe, created)
    val ready = history.any { it.address in picked } || pickedTags.isNotEmpty()

    // What was recorded when the screen opened. A tracker still being heard would otherwise keep changing the pages.
    val order = remember(history.isEmpty()) {
        history.sortedWith(compareBy({ it.address != address }, { !it.flagged }, { -it.lastSeenMs }))
    }
    val report by produceState<ReportPdf?>(null, choice, order) { value = if (ready) makeReport(choice, order) else null }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let { onSave(it, choice, order) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tracker report") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = {
                            val name = "BluePulse-tracker-report-${java.time.LocalDate.now()}.pdf"
                            runCatching { save.launch(name) }.onFailure { onNoPicker() }
                        },
                        enabled = ready, modifier = Modifier.weight(1f)
                    ) { Text("Save PDF") }
                    Button(onClick = { onShare(choice, order) }, enabled = ready, modifier = Modifier.weight(1f)) { Text("Share PDF") }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            // The list ends above the buttons and the keyboard, so neither covers the notes while typing.
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    "Puts when and where this phone heard a tracker into a PDF you can give to the police or someone you trust. " +
                        "It's made on this phone, and nobody gets it unless you share it.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            item {
                Text(
                    "If you feel unsafe, go somewhere public or call the police first.",
                    style = MaterialTheme.typography.titleSmall
                )
            }
            item {
                Text("Trackers in the report", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading().padding(top = 8.dp))
                Text(
                    "Many trackers change their address, so the same one can be listed more than once.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(if (showAll) order else order.take(FIRST_SHOWN), key = { "t-${it.address}" }) { e ->
                Pick(
                    e.address in picked,
                    title = e.type.label + if (e.flagged) " (flagged)" else "",
                    detail = "${e.address} • last ${fmt.format(Date(e.lastSeenMs))}"
                ) { on -> picked = if (on) picked + e.address else picked - e.address }
            }
            if (!showAll && order.size > FIRST_SHOWN) {
                item { TextButton(onClick = { showAll = true }) { Text("Show all ${order.size}") } }
            }
            if (foundTags.isNotEmpty()) {
                item {
                    Text("Trackers you tapped (NFC)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading().padding(top = 8.dp))
                    Text(
                        "Add the one you found: its link and serial number help the police find the owner.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(foundTags, key = { "n-${it.timeMs}" }) { t ->
                    Pick(
                        t.timeMs in pickedTags,
                        title = t.note.ifBlank { "Found tracker" },
                        detail = "Read ${fmt.format(Date(t.timeMs))}"
                    ) { on -> pickedTags = if (on) pickedTags + t.timeMs else pickedTags - t.timeMs }
                }
            }
            if (hasSafePlaces) {
                item {
                    Row(
                        Modifier.fillMaxWidth().toggleable(hideSafe, role = Role.Switch, onValueChange = { hideSafe = it }).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Leave out the position of my safe places", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "The report gives their names, like Home, but not where they are.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = hideSafe, onCheckedChange = null)
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = notes, onValueChange = { notes = it.take(MAX_NOTES) }, minLines = 3, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Your notes (optional)") },
                    placeholder = { Text("Where you found it, what it was attached to, who you told…") }
                )
            }
            item {
                val pages = report?.pages?.size
                Text(
                    if (pages == null) "Preview" else "Preview ($pages ${if (pages == 1) "page" else "pages"})",
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    if (ready) "Check the places before you share it: they show where you've been." else "Pick at least one tracker.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            report?.let { r ->
                itemsIndexed(r.pages) { i, page ->
                    Canvas(
                        Modifier.fillMaxWidth().aspectRatio(r.width.toFloat() / r.height)
                            .background(Color.White).border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            .semantics { contentDescription = "Report page ${i + 1} of ${r.pages.size}" }
                    ) {
                        val s = size.width / r.width
                        scale(s, s, pivot = Offset.Zero) { drawIntoCanvas { page.draw(it.nativeCanvas) } }
                    }
                }
            }
        }
    }
}

private const val FIRST_SHOWN = 5
private const val MAX_NOTES = 4_000

@Composable
private fun Pick(checked: Boolean, title: String, detail: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
