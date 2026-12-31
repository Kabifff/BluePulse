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

import kotlin.math.roundToInt
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.domain.ScanLogDevice
import com.stpaulmesh.bluepulse.domain.ScanLogEntry
import java.text.DateFormat
import java.util.Date

/** Long-term log of every device heard while scanning, per minute, with charts and JSON export. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanLogScreen(
    enabled: Boolean,
    days: Int,
    devices: List<ScanLogDevice>,
    sizeBytes: Long,
    loading: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onDaysChange: (Int) -> Unit,
    onRefresh: () -> Unit,
    loadEntries: suspend (String) -> List<ScanLogEntry>,
    onExport: (address: String?) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    LaunchedEffect(Unit) { onRefresh() }
    var selected by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scan log") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = {
                    if (devices.isNotEmpty()) {
                        IconButton(onClick = { onExport(null) }) { Icon(Icons.Filled.Share, contentDescription = "Export the whole log as JSON") }
                        IconButton(onClick = { confirmClear = true }) { Icon(Icons.Filled.Delete, contentDescription = "Delete the log") }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToggleRow(
                            "Keep a scan log",
                            "While Blue Pulse scans (in the app or in the background), save how often and how strongly " +
                                "each device was heard, once a minute. Stays on this phone.",
                            enabled, onEnabledChange
                        )
                        Text("Keep for", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1, 7, 30).forEach { d ->
                                FilterChip(selected = days == d, onClick = { onDaysChange(d) }, label = { Text(if (d == 1) "1 day" else "$d days") })
                            }
                        }
                        Text(
                            "${devices.size} devices • ${formatBytes(sizeBytes)} used",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (!loading && devices.isEmpty()) {
                item {
                    Text(
                        if (enabled) "Nothing logged yet. Start a scan and come back in a minute or two."
                        else "Turn the log on, then scan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(devices, key = { it.address }) { d ->
                val open = selected == d.address
                Card(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Hide the graph" else "Show the graph") { selected = if (open) null else d.address }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(d.name ?: "Unnamed device", style = MaterialTheme.typography.titleSmall)
                        Text(d.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Heard during ${formatMinutes(d.minutes)} • average ${d.avgRssi} dBm, best ${d.bestRssi} dBm",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text("${fmt.format(Date(d.firstMs))} – ${fmt.format(Date(d.lastMs))}", style = MaterialTheme.typography.bodySmall)
                        if (open) {
                            var entries by remember(d.address) { mutableStateOf<List<ScanLogEntry>?>(null) }
                            LaunchedEffect(d.address) { entries = loadEntries(d.address) }
                            val list = entries
                            if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                            else LogChart(list)
                            TextButton(onClick = { onExport(d.address) }) { Text("Export this device as JSON") }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Delete the scan log?") },
            text = { Text("This deletes every logged minute on this phone.") },
            confirmButton = { TextButton(onClick = { onClear(); confirmClear = false }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

/** Average signal per minute (line) with the minute's weakest-to-strongest range (light bars). */
@Composable
private fun LogChart(entries: List<ScanLogEntry>) {
    if (entries.isEmpty()) return
    val line = MaterialTheme.colorScheme.primary
    val band = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val ink = rememberChartInk()
    val context = LocalContext.current
    val from = entries.first().minuteMs
    val to = maxOf(entries.last().minuteMs, from + 60_000)
    val lo = minOf(-100, entries.minOf { it.minRssi })
    val hi = maxOf(-30, entries.maxOf { it.maxRssi })
    val columns = timeColumns(context, from, to)
    val spoken = "Signal log from ${columns.first().second} to ${columns.last().second}: average ${entries.map { it.avgRssi }.average().roundToInt()} dBm, " +
        "between ${entries.minOf { it.minRssi }} and ${entries.maxOf { it.maxRssi }}"
    Canvas(Modifier.fillMaxWidth().height(170.dp).padding(vertical = 6.dp).semantics { contentDescription = spoken }) {
        fun share(r: Int) = (hi - r).toFloat() / (hi - lo)
        val plot = with(ink) { axes(listOf(-50, -70, -90).map { share(it) to "−${-it}" }, columns) }
        fun x(t: Long) = plot.left + plot.width * (t - from).toFloat() / (to - from)
        fun y(r: Int) = plot.top + plot.height * share(r)
        val bar = maxOf(1.dp.toPx(), plot.width / ((to - from) / 60_000f + 1))
        entries.forEach { e -> drawLine(band, Offset(x(e.minuteMs), y(e.minRssi)), Offset(x(e.minuteMs), y(e.maxRssi)), strokeWidth = bar) }
        val path = Path()
        var last: Long? = null
        entries.forEach { e ->
            // Break the line where the device wasn't heard for over 5 minutes.
            if (last == null || e.minuteMs - last!! > 5 * 60_000) path.moveTo(x(e.minuteMs), y(e.avgRssi))
            else path.lineTo(x(e.minuteMs), y(e.avgRssi))
            last = e.minuteMs
        }
        drawPath(path, line, style = Stroke(width = 1.5.dp.toPx()))
    }
    Text(
        "Signal in dBm. The line is each minute's average; the shading is its range.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun formatMinutes(m: Int) = when {
    m < 60 -> "$m min"
    m < 48 * 60 -> "${m / 60} h ${m % 60} min"
    else -> "${m / 1440} days"
}

private fun formatBytes(b: Long) = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "${b / 1024} KB"
    else -> "%.1f MB".format(b / (1024.0 * 1024.0))
}
