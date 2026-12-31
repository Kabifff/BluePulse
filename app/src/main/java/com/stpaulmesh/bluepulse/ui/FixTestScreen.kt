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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.FixTest
import com.stpaulmesh.bluepulse.domain.FixComparison
import com.stpaulmesh.bluepulse.domain.FixProbe
import com.stpaulmesh.bluepulse.domain.FixReading
import com.stpaulmesh.bluepulse.domain.FixResult
import com.stpaulmesh.bluepulse.domain.FixVerdict
import com.stpaulmesh.bluepulse.domain.SourcesReport
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.LevelMedium
import com.stpaulmesh.bluepulse.ui.theme.LevelSevere
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Measure, change one thing, measure again: did it help? */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FixTestScreen(
    test: FixTest,
    run: FixRun?,
    report: SourcesReport?,
    isScanning: Boolean,
    onStartScanning: () -> Unit,
    onMeasure: () -> Unit,
    onCancel: () -> Unit,
    onNextFix: () -> Unit,
    onStartOver: () -> Unit,
    onBack: () -> Unit
) {
    val view = LocalView.current
    DisposableEffect(run != null) {
        // Android slows scanning down while the screen is off, so the measurement needs it on.
        if (run != null) view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Before/after test") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!isScanning) {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("The test needs the monitor running.", Modifier.weight(1f))
                        Button(onClick = onStartScanning) { Text("Start") }
                    }
                }
            }
            val before = test.before
            val after = test.after
            when {
                run != null -> RunCard(run, isScanning, onCancel)
                before == null -> StartCard(isScanning, onMeasure)
                after == null -> ChangeCard(before, report, isScanning, onMeasure, onStartOver)
                else -> ResultCard(before, after, isScanning, onMeasure, onNextFix, onStartOver)
            }
            Text(
                "This counts the packets nearby devices send out so others can find them, which shows how clear the air is. " +
                    "It can't hear your headphones' sound, so listen for yourself too.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StartCard(ready: Boolean, onMeasure: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Does a fix really help?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.asHeading())
            Steps(
                "Put the phone down where you have Bluetooth trouble.",
                "Tap Measure before and leave the phone alone for about a minute.",
                "Change one thing, like your router's channel, or switch off a suspect.",
                "Put the phone back in the same spot and measure again."
            )
            Button(onClick = onMeasure, enabled = ready, modifier = Modifier.fillMaxWidth()) { Text("Measure before") }
        }
    }
}

@Composable
private fun RunCard(run: FixRun, isScanning: Boolean, onCancel: () -> Unit) {
    val left = ceil(FixProbe.TOTAL_SECONDS - run.seconds).toInt().coerceAtLeast(0)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (run.isAfter) "Measuring after" else "Measuring before", style = MaterialTheme.typography.titleLarge)
            Text(
                when {
                    !isScanning -> "Paused: the monitor is off."
                    run.counting -> "$left seconds left"
                    run.seconds == 0.0 -> "Put the phone down. Starting in a few seconds…"
                    else -> "Paused. It carries on by itself when the scan is running again."
                },
                style = MaterialTheme.typography.bodyLarge
            )
            LinearProgressIndicator(progress = { (run.seconds / FixProbe.TOTAL_SECONDS).toFloat() }, modifier = Modifier.fillMaxWidth())
            Text("Leave the phone where it is, with this screen open.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun ChangeCard(before: FixReading, report: SourcesReport?, ready: Boolean, onMeasure: () -> Unit, onStartOver: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Now change one thing", style = MaterialTheme.typography.titleLarge, modifier = Modifier.asHeading())
            Text(
                "Before: ${before.packetsPerSecond.roundToInt()} packets a second from ${before.devices.size} devices, ${timeOf(before)}.",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "Then put the phone back in the same spot and measure again. Sooner is better: devices come and go, and only the ones heard both times count.",
                style = MaterialTheme.typography.bodyMedium
            )
            Button(onClick = onMeasure, enabled = ready, modifier = Modifier.fillMaxWidth()) { Text("Measure after") }
            TextButton(onClick = onStartOver) { Text("Start over") }
        }
    }
    report?.sources?.firstOrNull()?.let { top ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("What to try", style = MaterialTheme.typography.titleSmall, modifier = Modifier.asHeading())
                Text("Biggest source here: ${top.title}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                top.fixes.take(3).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultCard(
    before: FixReading,
    after: FixReading,
    ready: Boolean,
    onMeasure: () -> Unit,
    onNextFix: () -> Unit,
    onStartOver: () -> Unit
) {
    val r = remember(before, after) { FixComparison.compare(before, after) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                headline(r),
                style = MaterialTheme.typography.headlineSmall,
                color = when {
                    r.moved -> LevelMedium
                    r.verdict == FixVerdict.BETTER -> LevelLow
                    r.verdict == FixVerdict.WORSE -> LevelSevere
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
            Text(explanation(r), style = MaterialTheme.typography.bodyMedium)
            if (r.verdict != FixVerdict.TOO_FEW) {
                Fact("Packets a second", "${r.beforePerSecond.roundToInt()}", "${r.afterPerSecond.roundToInt()}")
            }
            Fact("Measured", timeOf(before), timeOf(after))
            wifiChanges(before, after).forEach { (name, b, a) -> Fact(name, b, a) }
            Text(
                "Compared ${count(r.compared, "device")} heard both times." +
                    if (r.leftOut > 0) " Left out ${r.leftOut} that came, went, or were too quiet." else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onNextFix) { Text("Try another fix") }
                OutlinedButton(onClick = onMeasure, enabled = ready) { Text("Measure after again") }
                TextButton(onClick = onStartOver) { Text("Start over") }
            }
            Text(
                "Try another fix keeps this result as the new “before”.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal fun headline(r: FixResult): String = when {
    r.verdict == FixVerdict.TOO_FEW -> "Not enough to compare"
    r.moved -> "Something moved"
    r.verdict == FixVerdict.BETTER -> "It helped"
    r.verdict == FixVerdict.WORSE -> "It got worse"
    r.verdict == FixVerdict.SAME -> "No real difference"
    else -> "Can't tell"
}

internal fun explanation(r: FixResult): String {
    val change = if (r.changePercent >= 0) "${r.changePercent}% more" else "${-r.changePercent}% fewer"
    val range = "likely between ${signed(r.lowPercent)} and ${signed(r.highPercent)}"
    return when {
        r.verdict == FixVerdict.TOO_FEW ->
            "Only ${r.compared} of the same devices were heard both times, and it takes ${FixComparison.MIN_DEVICES}. " +
                "Many change their address every 15 minutes or so. Start over and measure again sooner."
        r.moved ->
            "The same devices were about ${abs(r.signalShiftDb)} dB ${if (r.signalShiftDb > 0) "stronger" else "weaker"} the second time, " +
                "so the phone or the devices aren't where they were. That changes reception by itself ($change packets got through). " +
                "Put the phone back in the same spot and measure after again."
        r.verdict == FixVerdict.BETTER || r.verdict == FixVerdict.WORSE ->
            "$change packets got through than before ($range)." +
                if (r.verdict == FixVerdict.WORSE) " You may want to undo it." else ""
        r.verdict == FixVerdict.SAME ->
            "About as many packets got through as before ($range). If the trouble is gone all the same, keep the change."
        else ->
            "Reception goes up and down too much here to be sure. The change was ${signed(r.changePercent)}, but $range. Measure after again."
    }
}

private fun signed(percent: Int) = if (percent > 0) "+$percent%" else if (percent < 0) "−${-percent}%" else "0%"

private fun count(n: Int, one: String) = "$n $one${if (n == 1) "" else "s"}"

/** The Wi-Fi facts that aren't the same both times: name, before, after. */
internal fun wifiChanges(before: FixReading, after: FixReading): List<Triple<String, String, String>> {
    fun facts(r: FixReading) = r.wifi.associate { it.substringBefore(": ") to it.substringAfter(": ") }
    val b = facts(before)
    val a = facts(after)
    return b.keys.filter { it in a && a[it] != b[it] }.map { Triple(it, b.getValue(it), a.getValue(it)) }
}

@Composable
private fun Fact(name: String, before: String, after: String) {
    Column {
        Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("$before → $after", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Steps(vararg steps: String) {
    Column {
        steps.forEachIndexed { i, step ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text("${i + 1}.", fontWeight = FontWeight.SemiBold, modifier = Modifier.width(22.dp))
                Text(step, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Just the time today; the day too when it was measured earlier. */
private fun timeOf(r: FixReading): String {
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(r.timeMs))
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(r.timeMs).atZone(zone).toLocalDate() == LocalDate.now(zone)
    return if (today) time else "${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(r.timeMs))}, $time"
}
