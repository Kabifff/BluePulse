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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.domain.BatteryReading
import com.stpaulmesh.bluepulse.domain.BatterySummary
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.LevelMedium
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private val WINDOWS = listOf("1 day" to 1, "7 days" to 7, "30 days" to 30)

/** Battery levels of your Bluetooth devices over time, with drain rate, charges and a low-battery alert. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryScreen(
    summaries: List<BatterySummary>,
    readings: List<BatteryReading>,
    alertOn: Boolean,
    alertPercent: Int,
    onAlertChange: (Boolean) -> Unit,
    onAlertPercentChange: (Int) -> Unit,
    onRefresh: () -> Unit,
    onForget: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    var selected by remember { mutableStateOf<String?>(null) }
    var days by remember { mutableStateOf(7) }
    var confirmClear by remember { mutableStateOf(false) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    LaunchedEffect(Unit) { onRefresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Battery history") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = onRefresh) { Icon(Icons.Filled.Refresh, contentDescription = "Read batteries now") }
                    if (summaries.isNotEmpty()) IconButton(onClick = { confirmClear = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Clear battery history")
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
                    Column(Modifier.padding(16.dp)) {
                        ToggleRow(
                            "Low-battery alert",
                            "Notify me once when a Bluetooth device drops below $alertPercent%.",
                            alertOn, onAlertChange
                        )
                        if (alertOn) {
                            var slider by remember(alertPercent) { mutableFloatStateOf(alertPercent.toFloat()) }
                            Slider(
                                value = slider,
                                onValueChange = { slider = it },
                                onValueChangeFinished = { onAlertPercentChange(slider.roundToInt()) },
                                valueRange = 5f..50f,
                                steps = 8
                            )
                        }
                    }
                }
            }
            if (summaries.isEmpty()) {
                item {
                    Text(
                        "No readings yet. Blue Pulse saves a battery level whenever a headset, watch, keyboard or pair of " +
                            "AirPods reports one, including when they connect with the app closed. Readings stay on this " +
                            "phone for 30 days.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(summaries, key = { it.key }) { s ->
                val open = selected == s.key
                Card(Modifier.fillMaxWidth().clickable { selected = if (open) null else s.key }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(
                                "${s.latest.percent}%" + if (s.latest.charging) " ⚡" else "",
                                style = MaterialTheme.typography.titleMedium,
                                color = levelColor(s.latest.percent)
                            )
                        }
                        Text("Updated ${fmt.format(Date(s.latest.timeMs))}", style = MaterialTheme.typography.bodySmall)
                        s.drainPerHour?.let { rate ->
                            val left = s.hoursLeft?.let { h -> " • about ${formatHours(h)} left" } ?: ""
                            Text("Uses about ${"%.1f".format(rate)}% an hour$left", style = MaterialTheme.typography.bodySmall)
                        }
                        s.charges.lastOrNull()?.let { c ->
                            Text(
                                "Last charged ${fmt.format(Date(c.endMs))} (${c.fromPercent}% → ${c.toPercent}%)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (open) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                                WINDOWS.forEach { (label, d) ->
                                    FilterChip(selected = days == d, onClick = { days = d }, label = { Text(label) })
                                }
                            }
                            val now = System.currentTimeMillis()
                            val from = now - days * 24 * 60 * 60_000L
                            BatteryChart(readings.filter { it.key == s.key && it.timeMs >= from }, from, now)
                            Text(
                                "${s.charges.size} charge(s) recorded",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = { onForget(s.key) }) { Text("Forget this device's history") }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear battery history?") },
            text = { Text("This deletes every saved battery reading on this phone.") },
            confirmButton = { TextButton(onClick = { onClear(); confirmClear = false }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun levelColor(p: Int) = when {
    p <= 20 -> LevelHigh
    p <= 40 -> LevelMedium
    else -> LevelLow
}

private fun formatHours(h: Double): String = when {
    h < 1 -> "${(h * 60).roundToInt()} min"
    h < 48 -> "${h.roundToInt()} h"
    else -> "${(h / 24).roundToInt()} days"
}

/** Battery level against time: 0-100 % up the side, [fromMs]..[toMs] across. */
@Composable
private fun BatteryChart(points: List<BatteryReading>, fromMs: Long, toMs: Long) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Canvas(Modifier.fillMaxWidth().height(140.dp).padding(vertical = 6.dp)) {
        listOf(0f, 0.5f, 1f).forEach { f ->
            drawLine(grid, Offset(0f, size.height * f), Offset(size.width, size.height * f), strokeWidth = 1.dp.toPx())
        }
        if (points.isEmpty()) return@Canvas
        val span = (toMs - fromMs).coerceAtLeast(1)
        fun x(t: Long) = size.width * (t - fromMs).toFloat() / span
        fun y(p: Int) = size.height * (1f - p / 100f)
        val path = Path()
        points.forEachIndexed { i, r -> if (i == 0) path.moveTo(x(r.timeMs), y(r.percent)) else path.lineTo(x(r.timeMs), y(r.percent)) }
        // Hold the last level up to now.
        path.lineTo(size.width, y(points.last().percent))
        drawPath(path, line, style = Stroke(width = 2.dp.toPx()))
        points.forEach { r -> drawCircle(line, 2.5.dp.toPx(), Offset(x(r.timeMs), y(r.percent))) }
    }
    Text("Gridlines at 0, 50 and 100%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
