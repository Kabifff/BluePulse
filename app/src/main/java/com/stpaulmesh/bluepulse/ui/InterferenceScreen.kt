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

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stpaulmesh.bluepulse.data.WifiState
import com.stpaulmesh.bluepulse.data.WifiStatus
import com.stpaulmesh.bluepulse.domain.BurstDetector
import com.stpaulmesh.bluepulse.domain.FindTarget
import com.stpaulmesh.bluepulse.domain.FixAction
import com.stpaulmesh.bluepulse.domain.Impact
import com.stpaulmesh.bluepulse.domain.InterferenceSource
import com.stpaulmesh.bluepulse.domain.InterferenceSourceAnalyzer
import com.stpaulmesh.bluepulse.domain.NoiseHour
import com.stpaulmesh.bluepulse.domain.NoiseStats
import com.stpaulmesh.bluepulse.domain.ReceptionSecond
import com.stpaulmesh.bluepulse.domain.SourceKind
import com.stpaulmesh.bluepulse.domain.SourcesReport
import com.stpaulmesh.bluepulse.domain.WifiAp
import com.stpaulmesh.bluepulse.domain.WifiBand
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.LevelMedium
import com.stpaulmesh.bluepulse.ui.theme.LevelSevere
import com.stpaulmesh.bluepulse.ui.theme.LocalPulseColors
import com.stpaulmesh.bluepulse.ui.theme.PulseColors
import com.stpaulmesh.bluepulse.ui.theme.TrackerAccent
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InterferenceScreen(
    report: SourcesReport?,
    wifi: WifiState,
    isScanning: Boolean,
    onStartScanning: () -> Unit,
    onFind: (FindTarget) -> Unit,
    onAction: (FixAction, InterferenceSource) -> Unit,
    onAllowWifi: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    /** A "before" is saved, waiting for its "after". */
    fixTestStarted: Boolean = false,
    onFixTest: () -> Unit = {},
    noiseHours: List<NoiseHour> = emptyList(),
    onNoiseHistory: () -> Unit = {},
    bottomBar: @Composable () -> Unit
) {
    var showSuspects by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Interference") }) },
        bottomBar = bottomBar
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!isScanning) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Start the monitor to include Bluetooth devices and reception drops.",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = onStartScanning) { Text("Start") }
                        }
                    }
                }
            }

            wifiNotice(wifi.status)?.let { (text, button) ->
                item {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(text, style = MaterialTheme.typography.bodyMedium)
                            if (button != null) {
                                TextButton(
                                    onClick = if (wifi.status == WifiStatus.NO_PERMISSION) onAllowWifi else onOpenLocationSettings,
                                    modifier = Modifier.align(Alignment.End)
                                ) { Text(button) }
                            }
                        }
                    }
                }
            }

            item { SummaryCard(report, wifi.status == WifiStatus.OK) }

            if (report != null && report.wifi24.isNotEmpty()) {
                item { BandMapCard(report) }
            }

            if (report != null && report.sources.isNotEmpty()) {
                item {
                    Text(
                        "Sources, biggest first",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.asHeading().padding(top = 4.dp)
                    )
                }
                items(report.sources, key = { it.id }) { source ->
                    SourceCard(Modifier.animateItem(), source, onFind, onAction, onFixTest)
                }
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Before/after test", style = MaterialTheme.typography.titleSmall, modifier = Modifier.asHeading())
                        Text(
                            if (fixTestStarted) "Your first measurement is saved. Change one thing, then measure again."
                            else "Find out whether a fix really helps: measure, change one thing, and measure again.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedButton(onClick = onFixTest, modifier = Modifier.padding(top = 8.dp)) {
                            Text(if (fixTestStarted) "Continue the test" else "Test a fix")
                        }
                    }
                }
            }

            item { ReceptionCard(report, isScanning) { onFind(FindTarget.Reception) } }

            item {
                val hour = rememberHourLabel()
                val finding = remember(noiseHours, hour) { noiseHeadline(NoiseStats.summarize(noiseHours), hour) }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("History", style = MaterialTheme.typography.titleSmall, modifier = Modifier.asHeading())
                        Text(
                            finding?.let { "$it." } ?: "See which hours and days are busiest, once the monitor has run for a while.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedButton(onClick = onNoiseHistory, modifier = Modifier.padding(top = 8.dp)) { Text("See history") }
                    }
                }
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Things no radio app can see",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { showSuspects = !showSuspects }) {
                                Text(if (showSuspects) "Hide" else "Show ${InterferenceSourceAnalyzer.UNSEEN_SUSPECTS.size}")
                            }
                        }
                        if (showSuspects) SuspectList()
                        else Text(
                            "Microwave ovens, USB 3 gear, wireless cameras and more, with what to do about each.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Text(
                    "Phones can't see raw radio energy, so Blue Pulse ranks sources from what your Bluetooth and Wi-Fi " +
                        "radios report: signal strength, channels, how busy networks say they are, how often devices " +
                        "transmit, and sudden drops in reception. Devices you've marked as yours are left out.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun wifiNotice(status: WifiStatus): Pair<String, String?>? = when (status) {
    WifiStatus.NO_PERMISSION -> "Wi-Fi is the most common cause of Bluetooth interference. Android only lists nearby " +
        "Wi-Fi networks to apps allowed to use Location. Blue Pulse doesn't use it to find where you are." to "Allow"
    WifiStatus.LOCATION_OFF -> "Turn on Location to see Wi-Fi networks. Android hides Wi-Fi scan results while it's off." to "Open settings"
    WifiStatus.WIFI_OFF -> "Wi-Fi is off on this phone, so nearby networks can't be listed." to null
    else -> null
}

@Composable
fun impactColor(impact: Impact): Color = impactColor(impact, LocalPulseColors.current)

/** For drawing code, which can't read the theme itself. */
private fun impactColor(impact: Impact, colors: PulseColors): Color = when (impact) {
    Impact.HIGH -> colors.severe
    Impact.MEDIUM -> colors.medium
    Impact.LOW -> colors.low
}

@Composable
private fun kindColor(kind: SourceKind): Color = when (kind) {
    SourceKind.OWN_WIFI, SourceKind.WIFI -> MaterialTheme.colorScheme.primary
    SourceKind.BLUETOOTH -> MaterialTheme.colorScheme.tertiary
    SourceKind.CROWD -> MaterialTheme.colorScheme.secondary
    SourceKind.BURSTS -> TrackerAccent
}

@Composable
private fun SummaryCard(report: SourcesReport?, wifiOk: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (report == null) {
                Text("Checking…", style = MaterialTheme.typography.titleLarge)
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = levelDot(report.level), modifier = Modifier.size(14.dp), shape = CircleShape) {}
                Spacer(Modifier.width(8.dp))
                Text("Interference: ${report.level}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.asHeading())
            }
            Spacer(Modifier.height(6.dp))
            Text(report.headline, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(6.dp))
            val parts = buildList {
                if (wifiOk) add("${report.wifi24.size} Wi-Fi network${if (report.wifi24.size == 1) "" else "s"} on 2.4 GHz")
                add("${report.bluetoothCount} Bluetooth device${if (report.bluetoothCount == 1) "" else "s"}")
                report.reception?.let { add("reception ${it.percentOfNormal}% of normal") }
            }
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The 2.4 GHz band: Wi-Fi networks as humps (taller = stronger) over the strip Bluetooth hops across. */
@Composable
private fun BandMapCard(report: SourcesReport) {
    val measurer = rememberTextMeasurer()
    val scores = report.sources.associate { it.id to it.score }
    val own = MaterialTheme.colorScheme.primary
    val faint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val axis = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val bt = MaterialTheme.colorScheme.tertiary
    val good = LevelLow
    val levels = LocalPulseColors.current
    fun colorFor(ap: WifiAp): Color = when {
        ap.bssid in report.ownBssids -> own
        else -> scores["wifi:${ap.bssid}"]?.let { impactColor(Impact.of(it), levels) } ?: faint
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("2.4 GHz band", style = MaterialTheme.typography.titleSmall, modifier = Modifier.asHeading())
            Spacer(Modifier.height(8.dp))
            val spoken = "Map of the 2.4 GHz band. " + report.wifi24.sortedByDescending { it.rssi }.take(6).joinToString(". ") {
                "${it.ssid.ifBlank { "Hidden network" }}: channel ${WifiBand.channelOf(it.frequencyMhz) ?: "unknown"}, ${it.rssi} dBm" + if (it.bssid in report.ownBssids) ", yours" else ""
            } + (report.wifi24.size - 6).let { if (it > 0) ". And $it more" else "" }
            Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = spoken }) {
                val bottomPad = 34.dp.toPx()
                val base = size.height - bottomPad
                val plotH = base - 6.dp.toPx()
                fun x(mhz: Int) = (mhz - 2400) / 84f * size.width
                val small = TextStyle(fontSize = 10.sp, color = label)

                // Bluetooth's strip and its three pairing (advertising) channels
                drawRect(bt.copy(alpha = 0.16f), Offset(x(2402), base), Size(x(2480) - x(2402), 5.dp.toPx()))
                WifiBand.BLE_ADVERTISING.forEach { (ch, f) ->
                    drawLine(bt, Offset(x(f), base - 6.dp.toPx()), Offset(x(f), base + 5.dp.toPx()), strokeWidth = 2.dp.toPx())
                    val t = measurer.measure("$ch", small.copy(color = bt))
                    drawText(t, topLeft = Offset((x(f) - t.size.width / 2f).coerceIn(0f, size.width - t.size.width), base + 6.dp.toPx()))
                }

                // Wi-Fi networks, weakest first so the strong ones sit on top
                report.wifi24.sortedBy { it.rssi }.forEach { ap ->
                    val strength = ((ap.rssi + 95) / 65f).coerceIn(0.06f, 1f)
                    val top = base - plotH * strength
                    val x0 = x(ap.lowMhz)
                    val x1 = x(ap.highMhz)
                    val w = x1 - x0
                    val path = Path().apply {
                        moveTo(x0, base)
                        cubicTo(x0 + w * 0.12f, base, x0 + w * 0.12f, top, x0 + w * 0.28f, top)
                        lineTo(x1 - w * 0.28f, top)
                        cubicTo(x1 - w * 0.12f, top, x1 - w * 0.12f, base, x1, base)
                    }
                    val c = colorFor(ap)
                    drawPath(path, c.copy(alpha = 0.22f))
                    drawPath(path, c, style = Stroke(width = 1.5.dp.toPx()))
                }

                drawLine(axis, Offset(0f, base), Offset(size.width, base), strokeWidth = 1.dp.toPx())

                // Wi-Fi channel numbers, with the quietest one for your router marked
                WifiBand.CLEAN_CHANNELS.forEach { ch ->
                    val f = WifiBand.frequencyOf24(ch)
                    val best = ch == report.bestChannel
                    val style = small.copy(color = if (best) good else label, fontWeight = if (best) FontWeight.Bold else FontWeight.Normal)
                    val t = measurer.measure(if (best) "ch $ch ✓" else "ch $ch", style)
                    drawText(t, topLeft = Offset((x(f) - t.size.width / 2f).coerceIn(0f, size.width - t.size.width), base + 19.dp.toPx()))
                    if (best) {
                        drawRect(
                            good, Offset(x(f - 10), base - plotH), Size(x(f + 10) - x(f - 10), plotH),
                            style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                        )
                    }
                }
            }
            Text(
                "Humps are Wi-Fi networks: taller is stronger, colored by impact" + (if (report.ownBssids.isNotEmpty()) ", yours in blue" else "") +
                    ". Bluetooth hops across the whole strip; the ticks 37, 38 and 39 are the channels it uses to find and pair devices." +
                    (report.bestChannel?.let { " Channel $it is the quietest place for your router." } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SourceCard(
    modifier: Modifier,
    source: InterferenceSource,
    onFind: (FindTarget) -> Unit,
    onAction: (FixAction, InterferenceSource) -> Unit,
    onFixTest: () -> Unit
) {
    var open by rememberSaveable(source.id) { mutableStateOf(false) }
    val impact = source.impact
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Badge(source.kind.label, kindColor(source.kind))
                Spacer(Modifier.weight(1f))
                Badge(impact.label, impactColor(impact))
            }
            Spacer(Modifier.height(6.dp))
            Text(source.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(source.detail, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { source.score / 100f },
                color = impactColor(impact),
                trackColor = impactColor(impact).copy(alpha = 0.15f),
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                source.find?.let { target ->
                    Button(onClick = { onFind(target) }) { Text(if (target == FindTarget.Reception) "Reception meter" else "Find") }
                }
                OutlinedButton(onClick = { open = !open }) {
                    Text(if (open) "Hide fixes" else "How to fix")
                }
            }
            if (open) {
                Spacer(Modifier.height(8.dp))
                source.fixes.forEachIndexed { i, fix ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(22.dp))
                        Text(fix, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    source.actions.forEach { action ->
                        OutlinedButton(onClick = { onAction(action, source) }) { Text(action.label) }
                    }
                    OutlinedButton(onClick = onFixTest) { Text("Test a fix") }
                }
            }
        }
    }
}

@Composable
private fun ReceptionCard(report: SourcesReport?, isScanning: Boolean, onOpenMeter: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Bluetooth reception", style = MaterialTheme.typography.titleSmall, modifier = Modifier.asHeading())
            val now = report?.reception
            Text(
                when {
                    !isScanning -> "Start the monitor to watch for sudden drops, the sign of interference no scan can name."
                    now == null -> "Learning what normal looks like here. Give it about a minute."
                    else -> "${now.percentOfNormal}% of normal right now (${now.packetsPerSecond.roundToInt()} packets a second)."
                },
                style = MaterialTheme.typography.bodyMedium
            )
            report?.bursts?.takeIf { it.isNotEmpty() }?.let { bursts ->
                val fmt = DateFormat.getTimeInstance(DateFormat.SHORT)
                Text(
                    "Drops: " + bursts.joinToString(", ") { b ->
                        "${fmt.format(Date(b.startMs))} for ${InterferenceSourceAnalyzer.formatSeconds(b.durationSec)} (${b.lossPercent}% lost)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            OutlinedButton(onClick = onOpenMeter, modifier = Modifier.padding(top = 8.dp)) { Text("Reception meter") }
        }
    }
}

@Composable
private fun SuspectList() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InterferenceSourceAnalyzer.UNSEEN_SUSPECTS.forEach { s ->
            Column {
                Text(s.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(s.fix, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/**
 * Hunts for interference no scan can name. Turn the suspect on, then walk toward it: if the bars shrink as
 * you get closer, that's the culprit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceptionMeterScreen(
    history: () -> List<ReceptionSecond>,
    isScanning: Boolean,
    onStartScanning: () -> Unit,
    onBack: () -> Unit
) {
    var seconds by remember { mutableStateOf(history()) }
    LaunchedEffect(Unit) {
        while (true) {
            seconds = history()
            delay(1_000)
        }
    }
    val now = System.currentTimeMillis()
    val current = BurstDetector.current(seconds, now)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reception meter") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!isScanning) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Scanning is off.", Modifier.weight(1f))
                            Button(onClick = onStartScanning) { Text("Start Monitor") }
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val pct = current?.percentOfNormal
                        val color = when {
                            pct == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            pct >= 80 -> LevelLow
                            pct >= 50 -> LevelMedium
                            else -> LevelSevere
                        }
                        Text(pct?.let { "$it%" } ?: "—", style = MaterialTheme.typography.displayMedium, color = color, fontWeight = FontWeight.Bold)
                        Text(
                            if (current == null) "Learning what normal looks like here (about a minute)…"
                            else "of normal reception · ${current.packetsPerSecond.roundToInt()} packets a second (normal ${current.normalPerSecond.roundToInt()})",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(10.dp))
                        PacketBars(seconds.filter { it.valid }.takeLast(120), current?.normalPerSecond)
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("How to hunt with it", style = MaterialTheme.typography.titleSmall, modifier = Modifier.asHeading())
                        listOf(
                            "Let it settle for a minute so it learns what normal is here.",
                            "Turn on something you suspect: run the microwave with a cup of water in it, copy files to a USB 3 drive, switch on a camera or baby monitor.",
                            "Watch the bars. A sudden drop that lasts while it's running and recovers when it stops points at the culprit.",
                            "Carry the phone toward it. Reception gets worse the closer you get.",
                            "Then move your Bluetooth gear away from it, or use the fix below."
                        ).forEachIndexed { i, step ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text("${i + 1}.", fontWeight = FontWeight.SemiBold, modifier = Modifier.width(22.dp))
                                Text(step, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Usual suspects", style = MaterialTheme.typography.titleSmall, modifier = Modifier.asHeading())
                        Spacer(Modifier.height(6.dp))
                        SuspectList()
                    }
                }
            }
        }
    }
}

/** Packets heard each second (newest on the right), with the normal level as a dashed line. */
@Composable
private fun PacketBars(seconds: List<ReceptionSecond>, normal: Double?) {
    val bar = MaterialTheme.colorScheme.primary
    val low = LevelSevere
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    Column {
        val drops = if (normal == null) 0 else seconds.count { it.packets < normal * 0.45 }
        val spoken = if (seconds.isEmpty()) "Reception graph: nothing measured yet"
        else "Reception graph, last 2 minutes: ${seconds.last().packets} packets a second now" +
            (normal?.let { ", normal is ${it.roundToInt()}. " + if (drops == 0) "No drops" else "$drops second${if (drops == 1) "" else "s"} of drops" } ?: "")
        val ink = rememberChartInk()
        Canvas(Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = spoken }) {
            if (seconds.isEmpty()) return@Canvas
            val maxV = maxOf(seconds.maxOf { it.packets }.toDouble(), (normal ?: 0.0) * 1.3, 1.0)
            val mark = normal ?: maxV
            val plot = with(ink) {
                axes(
                    listOf((1 - mark / maxV).toFloat() to "${mark.roundToInt()}", 1f to "0"),
                    listOf(0f to "2 min ago", 0.5f to "1 min ago", 1f to "now")
                )
            }
            val slot = plot.width / 120f
            seconds.forEachIndexed { i, s ->
                val dropped = normal != null && s.packets < normal * 0.45
                // A silent second still shows as a red stub.
                val h = (s.packets / maxV * plot.height).toFloat().coerceAtLeast(if (dropped) 3.dp.toPx() else 0f)
                val x = plot.right - (seconds.size - i) * slot
                if (x < plot.left - 0.5f) return@forEachIndexed
                val c = if (dropped) low else bar
                drawRect(c, Offset(x, plot.bottom - h), Size((slot - 1f).coerceAtLeast(1f), h))
            }
            normal?.let {
                val y = (plot.bottom - it / maxV * plot.height).toFloat()
                drawLine(line, Offset(plot.left, y), Offset(plot.right, y), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            }
        }
        Text(
            "Packets heard each second · dashed line is normal · red bars are drops",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
