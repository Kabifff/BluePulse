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

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stpaulmesh.bluepulse.domain.NoiseHour
import com.stpaulmesh.bluepulse.domain.NoiseStats
import com.stpaulmesh.bluepulse.domain.NoiseSummary
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** "6 PM" or "18:00", as the phone shows the time. */
internal fun hourLabel(hour: Int, is24Hour: Boolean, locale: Locale): String =
    if (is24Hour) "%02d:00".format(locale, hour) else LocalTime.of(hour, 0).format(DateTimeFormatter.ofPattern("h\u00A0a", locale))

internal fun deviceCount(n: Double): String = n.roundToInt().let { "$it device${if (it == 1) "" else "s"}" }

/** "45 minutes", "3 hours": how long the app has listened. */
internal fun listeningTime(seconds: Long): String {
    val minutes = seconds / 60
    fun many(n: Long, word: String) = "$n $word${if (n == 1L) "" else "s"}"
    return if (minutes < 120) many(minutes, "minute") else many(minutes / 60, "hour")
}

/** The finding in one sentence, for the top of the page and the Interference tab. Null until there's one. */
internal fun noiseHeadline(s: NoiseSummary, hour: (Int) -> String): String? {
    val busiest = s.busiest ?: return null
    val quietest = s.quietest ?: return null
    return if (s.hoursDiffer) "Busiest around ${hour(busiest.hour)}, quietest around ${hour(quietest.hour)}"
    else "About as busy at every hour measured"
}

@Composable
internal fun rememberHourLabel(): (Int) -> String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24 = DateFormat.is24HourFormat(context)
    return remember(locale, is24) { { h -> hourLabel(h, is24, locale) } }
}

/** When the air is busiest: by hour of the day, and across the week. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoiseHistoryScreen(
    hours: List<NoiseHour>,
    isScanning: Boolean,
    onStartScanning: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    val s = remember(hours) { NoiseStats.summarize(hours) }
    val label = rememberHourLabel()
    var clearing by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Interference history") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!isScanning) {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("The monitor is off, so nothing is being added.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Button(onClick = onStartScanning) { Text("Start") }
                    }
                }
            }
            FindingsCard(s, label)
            if (s.hours.any { it != null }) {
                HoursCard(s, label)
                WeekCard(s, label)
            }
            Text(
                "Busy means many Bluetooth devices in earshot, not counting ones you've marked as yours. Hours are added while " +
                    "the monitor runs and the screen is on, wherever you are, so home and work are mixed together. " +
                    "Blue Pulse keeps eight weeks of counts on this phone, without names, addresses or places.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!s.isEmpty) TextButton(onClick = { clearing = true }) { Text("Clear history") }
        }
    }

    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text("Clear interference history?") },
            text = { Text("This removes every hour measured so far. It can't be undone.") },
            confirmButton = { TextButton(onClick = { clearing = false; onClear() }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun FindingsCard(s: NoiseSummary, label: (Int) -> String) {
    val locale = LocalConfiguration.current.locales[0]
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val headline = noiseHeadline(s, label)
            Text(headline ?: if (s.isEmpty) "Nothing measured yet" else "Still learning", style = MaterialTheme.typography.titleLarge)
            val busiest = s.busiest
            val quietest = s.quietest
            when {
                busiest == null || quietest == null -> Text(
                    "Leave the monitor running while you use your phone. The busiest hour shows once ${NoiseStats.MIN_HOURS} different " +
                        "hours have each been measured on ${NoiseStats.MIN_DAYS} days.",
                    style = MaterialTheme.typography.bodyMedium
                )
                s.hoursDiffer -> Text(
                    "About ${deviceCount(busiest.devices)} at ${label(busiest.hour)}, against ${quietest.devices.roundToInt()} at ${label(quietest.hour)}. " +
                        "If Bluetooth cuts out, try the quieter hours for pairing, updates and big transfers.",
                    style = MaterialTheme.typography.bodyMedium
                )
                else -> Text("About ${deviceCount(busiest.devices)} at most. The time of day makes little difference here.", style = MaterialTheme.typography.bodyMedium)
            }
            s.busiestDay?.let {
                Text(
                    "${it.day.getDisplayName(DateTextStyle.FULL, locale)}s are the busiest day, with about ${deviceCount(it.extra)} more than usual at the same hours.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (s.drops > 0) {
                Text(
                    "Reception suddenly dropped ${if (s.drops == 1) "once" else "${s.drops} times"}" +
                        (s.dropHour?.let { ", most often around ${label(it)}. A microwave oven or other gear used at that time could be the cause." } ?: "."),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (!s.isEmpty) {
                Text(
                    "From ${listeningTime(s.listenedSeconds)} of listening on ${s.days} day${if (s.days == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** One bar per hour of the day. Tap one for its number. */
@Composable
private fun HoursCard(s: NoiseSummary, label: (Int) -> String) {
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    var asList by rememberSaveable { mutableStateOf(false) }
    val measured = s.hours.filterNotNull()
    val shown = s.hours[picked ?: s.busiest?.hour ?: measured.maxBy { it.devices }.hour]
    val bar = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val small = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val spoken = "Devices by hour. " + measured.joinToString(", ") { "${label(it.hour)}: ${it.devices.roundToInt()}" }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Through the day", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
            Text(
                if (shown == null) "${label(picked!!)}: not measured yet"
                else "${label(shown.hour)}: about ${deviceCount(shown.devices)}, measured on ${shown.days} day${if (shown.days == 1) "" else "s"}",
                style = MaterialTheme.typography.bodyMedium
            )
            Canvas(
                Modifier.fillMaxWidth().height(150.dp)
                    .semantics { contentDescription = spoken }
                    .pointerInput(Unit) { detectTapGestures { picked = (it.x / size.width * 24).toInt().coerceIn(0, 23) } }
            ) {
                val base = size.height - 18.sp.toPx()
                val headroom = 16.sp.toPx()
                val top = max(measured.maxOf { it.devices }, 4.0)
                fun y(v: Double) = (base - (base - headroom) * (v / top)).toFloat()
                val step = if (top <= 10) 5 else if (top <= 30) 10 else if (top <= 60) 20 else 50
                for (v in 0..top.toInt() step step) {
                    drawLine(grid, Offset(0f, y(v.toDouble())), Offset(size.width, y(v.toDouble())), strokeWidth = 1.dp.toPx())
                    if (v > 0) measurer.measure("$v", small).let { drawText(it, topLeft = Offset(0f, y(v.toDouble()) - it.size.height)) }
                }
                val slot = size.width / 24
                s.hours.forEachIndexed { h, stat ->
                    if (stat == null) return@forEachIndexed
                    val barTop = minOf(y(stat.devices), base - 2.dp.toPx())
                    val strong = h == shown?.hour
                    val r = 3.dp.toPx()
                    val left = h * slot + 1.dp.toPx()
                    val w = slot - 2.dp.toPx()
                    val c = if (strong) bar else lerp(bar, Color.Gray, 0.25f).copy(alpha = 0.6f)
                    // Rounded at the top, square on the baseline.
                    val path = androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(left, barTop, left + w, base, CornerRadius(r), CornerRadius(r), CornerRadius.Zero, CornerRadius.Zero))
                    }
                    drawPath(path, c)
                }
                for (h in 0 until 24 step 6) {
                    val t = measurer.measure(label(h), small)
                    drawText(t, topLeft = Offset((h * slot).coerceAtMost(size.width - t.size.width), base + 3.dp.toPx()))
                }
            }
            if (asList) {
                measured.forEach {
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                        Text(label(it.hour), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(deviceCount(it.devices), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            TextButton(onClick = { asList = !asList }) { Text(if (asList) "Hide list" else "Show as a list") }
        }
    }
}

/** The week as a grid: a row per day, a square per hour, darker or brighter the busier it was. */
@Composable
private fun WeekCard(s: NoiseSummary, label: (Int) -> String) {
    val locale = LocalConfiguration.current.locales[0]
    val days = remember(locale) { WeekFields.of(locale).firstDayOfWeek.let { first -> List(7) { first.plus(it.toLong()) } } }
    val busy = MaterialTheme.colorScheme.primary
    val calm = lerp(MaterialTheme.colorScheme.surfaceContainerHighest, busy, 0.12f)
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val ring = MaterialTheme.colorScheme.onSurface
    val small = TextStyle(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val top = s.week.values.flatten().filterNotNull().maxOrNull() ?: return
    fun shade(v: Double) = lerp(calm, busy, (v / max(top, 1.0)).toFloat().coerceIn(0f, 1f))
    var picked by remember { mutableStateOf<Pair<DayOfWeek, Int>?>(null) }
    val names = days.map { it.getDisplayName(DateTextStyle.SHORT, locale) }
    val widest = remember(names) { names.maxOf { measurer.measure(it, small).size.width } }
    val spoken = "Devices by day. " + days.mapNotNull { d ->
        val row = s.week.getValue(d)
        val h = row.indices.filter { row[it] != null }.maxByOrNull { row[it]!! } ?: return@mapNotNull null
        "${d.getDisplayName(DateTextStyle.FULL, locale)}: most at ${label(h)}, ${row[h]!!.roundToInt()}"
    }.joinToString(". ")

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Across the week", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
            Text(
                picked?.let { (d, h) ->
                    "${d.getDisplayName(DateTextStyle.FULL, locale)}, ${label(h)}: " + (s.week.getValue(d)[h]?.let { "about ${deviceCount(it)}" } ?: "not measured yet")
                } ?: "Tap a square for its number.",
                style = MaterialTheme.typography.bodyMedium
            )
            Canvas(
                Modifier.fillMaxWidth().height(180.dp)
                    .semantics { contentDescription = spoken }
                    .pointerInput(days, widest) {
                        detectTapGestures {
                            val left = widest + 6.dp.toPx()
                            val base = size.height - 18.sp.toPx()
                            val h = ((it.x - left) / (size.width - left) * 24).toInt().coerceIn(0, 23)
                            picked = days[(it.y / base * 7).toInt().coerceIn(0, 6)] to h
                        }
                    }
            ) {
                val left = widest + 6.dp.toPx()
                val base = size.height - 18.sp.toPx()
                val w = (size.width - left) / 24
                val rowH = base / 7
                val gap = 2.dp.toPx()
                days.forEachIndexed { r, day ->
                    val name = measurer.measure(names[r], small)
                    drawText(name, topLeft = Offset(0f, r * rowH + (rowH - name.size.height) / 2))
                    s.week.getValue(day).forEachIndexed { h, v ->
                        val at = Offset(left + h * w + gap / 2, r * rowH + gap / 2)
                        val cell = Size(w - gap, rowH - gap)
                        val corner = CornerRadius(2.dp.toPx())
                        if (v == null) drawCircle(empty, 1.5.dp.toPx(), Offset(at.x + cell.width / 2, at.y + cell.height / 2))
                        else drawRoundRect(shade(v), at, cell, corner)
                        if (picked == day to h) drawRoundRect(ring, at, cell, corner, style = Stroke(1.5.dp.toPx()))
                    }
                }
                for (h in 0 until 24 step 6) {
                    val t = measurer.measure(label(h), small)
                    drawText(t, topLeft = Offset((left + h * w).coerceAtMost(size.width - t.size.width), base + 3.dp.toPx()))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val style = MaterialTheme.typography.labelSmall
                val c = MaterialTheme.colorScheme.onSurfaceVariant
                Text("0", style = style, color = c)
                for (f in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) Surface(Modifier.size(12.dp), color = shade(top * f), shape = RoundedCornerShape(2.dp)) {}
                Text("${deviceCount(top)} · dots: not measured", style = style, color = c)
            }
        }
    }
}
