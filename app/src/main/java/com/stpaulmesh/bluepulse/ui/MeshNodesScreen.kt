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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.decoder.MeshNode
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.MeshNodeList
import com.stpaulmesh.bluepulse.domain.MeshSort
import com.stpaulmesh.bluepulse.domain.TrackerDetectorEngine
import com.stpaulmesh.bluepulse.domain.sortedFor
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Reading a node's list: [reading] while it goes on, with [count] so far; [list] is the last one read. */
data class MeshState(
    val address: String,
    val reading: Boolean = false,
    val count: Int = 0,
    val list: MeshNodeList? = null,
    val error: String? = null
)

/** "5 min ago", "3 h ago", "12 days ago". The node's clock can be wrong, so a time in the future isn't believed. */
internal fun heardAgo(thenMs: Long?, nowMs: Long): String {
    val min = (nowMs - (thenMs ?: return "time not known")) / 60_000
    return when {
        min < -10 -> "time not known"
        min < 1 -> "just now"
        min < 60 -> "$min\u00A0min ago"
        min < 48 * 60 -> "${min / 60}\u00A0h ago"
        else -> "${min / (24 * 60)}\u00A0days ago"
    }
}

/** How a node is reached: the signal is only its own when it's heard directly. */
internal fun meshRoute(n: MeshNode): String = when {
    n.viaInternet -> "over the internet"
    n.hopsAway == null -> "distance in hops not known"
    n.hopsAway == 0 -> "direct" + (n.snr?.let { String.format(Locale.getDefault(), ", signal %+.1f\u00A0dB", it) } ?: "")
    else -> "${n.hopsAway} hop${if (n.hopsAway == 1) "" else "s"} away"
}

internal fun meshDistance(own: MeshNode?, n: MeshNode): String? {
    val a = GeoPoint(own?.latitude ?: return null, own.longitude ?: return null)
    val meters = TrackerDetectorEngine.distanceMeters(a, GeoPoint(n.latitude ?: return null, n.longitude ?: return null))
    return if (meters < 950) "about ${(meters / 50).roundToInt().coerceAtLeast(1) * 50}\u00A0m from your node"
    else String.format(Locale.getDefault(), "about %.1f\u00A0km from your node", meters / 1000)
}

private fun uptime(seconds: Long): String = when {
    seconds < 3600 -> "${seconds / 60} min"
    seconds < 48 * 3600 -> "${seconds / 3600} h"
    else -> "${seconds / 86_400} days"
}

private fun battery(n: MeshNode): String? = when {
    n.poweredExternally -> "Plugged in"
    n.batteryPercent != null -> "Battery ${n.batteryPercent}%"
    else -> null
}

/** What one Meshtastic node knows: itself, and every node it has heard of. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MeshNodesScreen(
    title: String,
    state: MeshState,
    onRead: () -> Unit,
    onBack: () -> Unit
) {
    var sort by rememberSaveable { mutableStateOf(MeshSort.HEARD) }
    val list = state.list
    val sorted = remember(list, sort) { list?.others?.sortedFor(sort).orEmpty() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (list != null) {
                        IconButton(onClick = onRead, enabled = !state.reading) { Icon(Icons.Filled.Refresh, contentDescription = "Read again") }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.reading) item(key = "reading") { ReadingCard(state.count) }
            state.error?.let { error ->
                item(key = "error") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(error, style = MaterialTheme.typography.bodyLarge)
                            Button(onClick = onRead) { Text("Try again") }
                        }
                    }
                }
            }
            if (list != null) {
                list.own?.let { item(key = "own") { OwnNodeCard(it) } }
                item(key = "summary") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (list.others.isEmpty()) "No other nodes yet" else "${list.others.size} other node${if (list.others.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        val recent = list.heardSince(list.readMs - 2 * 3_600_000L)
                        Text(
                            (if (list.others.isEmpty()) "" else "$recent heard in the last 2 hours · ") +
                                "read at ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(list.readMs))}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (list.others.size > 1) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MeshSort.entries.forEach { FilterChip(sort == it, { sort = it }, label = { Text(it.label) }) }
                            }
                        }
                    }
                }
                items(sorted, key = { it.num }) { NodeCard(Modifier.animateItem(), it, list.own, list.readMs) }
                item(key = "about") {
                    Text(
                        "This is the node's own list, which can include nodes that left long ago. A signal above 0 dB is strong; " +
                            "LoRa still works well below it. Newer firmware leaves other nodes' battery and position out of the list. " +
                            "Blue Pulse reads the list and disconnects. It sends nothing over the mesh and doesn't touch your messages.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadingCard(count: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (count == 0) "Connecting to the node…" else "Reading: $count node${if (count == 1) "" else "s"} so far", style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            if (count == 0) {
                Text(
                    "If the phone asks for a PIN, it's on the node's screen. Nodes without a screen usually use 123456.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun NodeBadge(n: MeshNode) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
        Box(Modifier.defaultMinSize(minWidth = 52.dp, minHeight = 40.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
            Text(n.badge, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1)
        }
    }
}

@Composable
private fun OwnNodeCard(n: MeshNode) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NodeBadge(n)
                Column {
                    Text(n.displayName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOfNotNull(n.hardware, n.role, n.id).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            fun percent(v: Float) = String.format(Locale.getDefault(), "%.1f%%", v)
            val facts = listOfNotNull(
                when {
                    n.poweredExternally -> "Power" to "Plugged in"
                    n.batteryPercent != null -> "Battery" to "${n.batteryPercent}%"
                    else -> null
                },
                n.voltage?.let { "Voltage" to String.format(Locale.getDefault(), "%.2f V", it) },
                n.channelUse?.let { "Channel in use" to percent(it) },
                n.airTime?.let { "Airtime used, last hour" to percent(it) },
                n.uptimeSeconds?.let { "Running for" to uptime(it) }
            )
            facts.forEach { (name, value) ->
                val low = name == "Battery" && (n.batteryPercent ?: 100) <= 20
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(if (low) "$value, low" else value, style = MaterialTheme.typography.bodyMedium, color = if (low) LevelHigh else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun NodeCard(modifier: Modifier, n: MeshNode, own: MeshNode?, readMs: Long) {
    Card(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NodeBadge(n)
            Column(Modifier.weight(1f)) {
                Text(n.displayName, style = MaterialTheme.typography.titleSmall)
                Text("Heard ${heardAgo(n.lastHeardMs, readMs)} · ${meshRoute(n)}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    listOfNotNull(n.hardware, n.role, battery(n), meshDistance(own, n)).ifEmpty { listOf(n.id) }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
