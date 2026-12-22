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

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.Favorite
import com.stpaulmesh.bluepulse.data.LinkState
import com.stpaulmesh.bluepulse.data.RssiPoint
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.domain.AdvancedInterferenceAnalyzer
import com.stpaulmesh.bluepulse.domain.DirectionConfidence
import com.stpaulmesh.bluepulse.domain.DirectionEstimator
import com.stpaulmesh.bluepulse.domain.DirectionFix
import com.stpaulmesh.bluepulse.domain.DirectLinkPolicy
import com.stpaulmesh.bluepulse.domain.HandoffCandidate
import com.stpaulmesh.bluepulse.domain.TrackerHandoff
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.domain.SignalTrend
import com.stpaulmesh.bluepulse.domain.Trend
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.LevelMedium
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

private const val BINS = 24

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinderScreen(
    address: String,
    device: DeviceRecord?,
    favorite: Favorite?,
    isScanning: Boolean,
    onStartScanning: () -> Unit,
    onBack: () -> Unit,
    playTone: (Int) -> Unit,
    stopTone: () -> Unit,
    onOpenMap: (Double, Double, String) -> Unit,
    /** Everything the scanner hears, so the finder can follow a tracker that changes its address. */
    devices: List<DeviceRecord> = emptyList(),
    /** Asks a tracker to play a sound; null when [device] isn't a tracker. */
    onRing: (() -> Unit)? = null,
    onFollowNewAddress: (String) -> Unit = {},
    /** Reading the signal over a direct connection when advertisements stop (saved devices only). */
    linkState: LinkState = LinkState.OFF,
    isConnectedToPhone: () -> Boolean = { false },
    onStartLink: () -> Unit = {},
    onStopLink: () -> Unit = {},
    /** Opens the Tile app to ring your own Tile; null when it isn't installed. */
    onOpenTileApp: (() -> Unit)? = null,
    /** Signed in to Tile (GitHub build), so [onRing] rings your own Tile with its key. */
    tileKeySaved: Boolean = false
) {
    val context = LocalContext.current
    val sensor = remember { HeadingSensor(context) }
    val heading by sensor.heading.collectAsStateWithLifecycle()
    val estimator = remember { DirectionEstimator(binCount = BINS) }
    val trend = remember { SignalTrend() }
    val analyzer = remember { AdvancedInterferenceAnalyzer() }

    var sweeping by remember { mutableStateOf(false) }
    var fix by remember { mutableStateOf<DirectionFix?>(null) }
    var covered by remember { mutableStateOf(BooleanArray(BINS)) }
    var latestRssi by remember { mutableStateOf(device?.rssi) }
    var trendNow by remember { mutableStateOf(Trend.STEADY) }
    var audioOn by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val history = remember { mutableStateListOf<RssiPoint>().apply { addAll(ScanManager.rssiHistory(address)) } }
    var lastHeardMs by remember { mutableStateOf(device?.lastSeenMs ?: System.currentTimeMillis()) }
    var handoffNote by remember { mutableStateOf<String?>(null) }
    // The tracker type outlives the old address's record, which the scanner forgets after a minute.
    var trackerType by remember {
        mutableStateOf(
            device?.trackerType?.takeIf { it.isTracker }
                ?: TrackerType.entries.firstOrNull { it.name == favorite?.trackerType }
                ?: device?.trackerType ?: TrackerType.STANDARD_BLE
        )
    }
    val owned = favorite?.owned == true
    LaunchedEffect(device?.trackerType) { device?.trackerType?.let { if (it.isTracker) trackerType = it } }
    val latestDevices by rememberUpdatedState(devices)
    val latestAddress by rememberUpdatedState(address)
    val latestFollow by rememberUpdatedState(onFollowNewAddress)

    // Sensors on while this screen is visible; keep portrait so the arrow matches the screen.
    DisposableEffect(Unit) {
        sensor.start()
        val activity = context as? Activity
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            sensor.stop()
            stopTone()
            if (activity != null && previous != null) activity.requestedOrientation = previous
        }
    }

    LaunchedEffect(address) {
        ScanManager.samples.filter { it.address == address }.collect { s ->
            latestRssi = s.rssi
            lastHeardMs = s.timeMs
            trend.add(s.timeMs, s.rssi)
            history.add(s)
            while (history.size > 600) history.removeAt(0)
            val h = heading
            if (sweeping && h != null) {
                estimator.addSample(h, s.rssi)
                fix = estimator.estimate()
                covered = estimator.coveredBins()
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            trendNow = trend.trend(System.currentTimeMillis())
            tick++
            delay(500)
        }
    }
    // Saved devices: when advertisements stop (a Tile connected to the Tile app often goes quiet),
    // read the signal over a direct connection instead. Disconnects when the finder closes.
    val latestScanning by rememberUpdatedState(isScanning)
    val latestConnected by rememberUpdatedState(isConnectedToPhone)
    val latestStartLink by rememberUpdatedState(onStartLink)
    val latestStopLink by rememberUpdatedState(onStopLink)
    DisposableEffect(address) { onDispose { latestStopLink() } }
    LaunchedEffect(address, favorite != null) {
        if (favorite == null) return@LaunchedEffect
        var linkOn = false
        while (true) {
            if (!linkOn && DirectLinkPolicy.shouldConnect(
                    isSaved = true,
                    connectedToPhone = latestConnected(),
                    silentForMs = System.currentTimeMillis() - lastHeardMs,
                    isScanning = latestScanning
                )
            ) {
                latestStartLink()
                linkOn = true
            }
            delay(1_000)
        }
    }
    // Follow a tracker that switches to a new Bluetooth address. Not for key finders or your own
    // Tile: they keep their address, so a "new" one would be someone else's.
    LaunchedEffect(trackerType, owned) {
        if (!trackerType.isTracker || trackerType == TrackerType.KEY_FINDER || (owned && trackerType == TrackerType.TILE)) return@LaunchedEffect
        while (true) {
            delay(1_000)
            val now = System.currentTimeMillis()
            val next = TrackerHandoff.findNewAddress(
                targetAddress = latestAddress,
                targetType = trackerType,
                targetLastHeardMs = lastHeardMs,
                targetLastRssi = latestRssi ?: -80,
                devices = latestDevices.map { HandoffCandidate(it.address, it.trackerType, it.firstSeenMs, it.lastSeenMs, it.rssi) },
                nowMs = now
            )
            if (next != null) {
                handoffNote = "The tracker changed its Bluetooth address (trackers do this for privacy). Now following $next."
                lastHeardMs = now
                latestFollow(next)
            }
        }
    }
    LaunchedEffect(audioOn) {
        while (audioOn) {
            latestRssi?.let(playTone)
            delay(700)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Find ${favorite?.nickname ?: device?.displayName ?: address}") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!isScanning) {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Scanning is off.", Modifier.weight(1f))
                        Button(onClick = onStartScanning) { Text("Start Monitor") }
                    }
                }
            }

            if (trackerType.isTracker) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(trackerType.label, style = MaterialTheme.typography.titleMedium)
                        val silentFor = (System.currentTimeMillis() + tick * 0L - lastHeardMs) / 1000
                        if (silentFor >= 5) {
                            Text(
                                "Not heard for $silentFor s — it may be out of range or changing its address.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LevelHigh
                            )
                        }
                        handoffNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                        if (owned && trackerType == TrackerType.TILE && tileKeySaved && onRing != null) {
                            Button(onClick = onRing, modifier = Modifier.padding(top = 8.dp)) { Text("Ring Tile") }
                            Text(
                                "Rings with your Tile account's key for ${com.stpaulmesh.bluepulse.tile.TILE_RING_SECONDS} seconds. " +
                                    "The arrow and the beeps keep working while it rings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (owned && trackerType == TrackerType.TILE && onOpenTileApp != null) {
                            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onOpenTileApp) { Text("Ring in Tile app") }
                                if (onRing != null) OutlinedButton(onClick = onRing) { Text("Try ring here") }
                            }
                            Text(
                                "Your Tile rings from the Tile app, which holds its key. Ring it there, then come back: " +
                                    "the arrow and the beeps keep working while it rings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (onRing != null) {
                            Button(onClick = onRing, modifier = Modifier.padding(top = 8.dp)) { Text("Ring tracker") }
                            Text(
                                ringHint(trackerType),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (favorite != null && linkState != LinkState.OFF) {
                Text(
                    when (linkState) {
                        LinkState.CONNECTING -> "Not heard lately: connecting directly to read its signal…"
                        LinkState.CONNECTED -> "Signal read over a direct connection (it stopped advertising, maybe because the Tile app is connected to it)."
                        else -> "Couldn't connect directly. It may be out of range; Blue Pulse keeps trying while this screen is open."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (linkState == LinkState.UNAVAILABLE) LevelHigh else MaterialTheme.colorScheme.primary
                )
            }

            // ---- Direction pointer
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Direction", style = MaterialTheme.typography.titleMedium)
                    if (!sensor.available) {
                        Text(
                            "This phone has no compass/rotation sensor, so the direction pointer can't work. Use Warmer/Colder below.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    } else {
                        DirectionPointer(fix = fix, heading = heading, covered = covered)
                        Text(directionHint(fix, heading, sweeping), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        fix?.let {
                            Text(
                                "Confidence: ${it.confidence.label} (${it.spreadDb.roundToInt()} dB difference, ${(it.coverage * 100).roundToInt()}% of circle)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(Modifier.padding(top = 4.dp))
                        Text(
                            "Hold the phone upright against your chest, screen facing you, and turn slowly in a full circle " +
                                "(about 10 seconds). Your body blocks the signal from behind, so the arrow settles on the " +
                                "direction you face when it's strongest. Walk a few steps that way and sweep again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                estimator.reset()
                                fix = null
                                covered = BooleanArray(BINS)
                                sweeping = true
                            }) { Text(if (fix == null) "Start sweep" else "New sweep") }
                            if (sweeping) OutlinedButton(onClick = { sweeping = false }) { Text("Hold arrow") }
                            else if (fix != null) OutlinedButton(onClick = { sweeping = true }) { Text("Keep refining") }
                        }
                    }
                }
            }

            // ---- Signal, distance, warmer/colder
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(latestRssi?.let { "$it dBm" } ?: "No signal yet", style = MaterialTheme.typography.headlineMedium)
                            latestRssi?.let { Text("≈ ${analyzer.calculateDistance(it)} m away (rough)", style = MaterialTheme.typography.bodyMedium) }
                        }
                        val trendColor = when (trendNow) {
                            Trend.WARMER -> LevelHigh
                            Trend.COLDER -> MaterialTheme.colorScheme.primary
                            Trend.STEADY -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Badge(
                            when (trendNow) {
                                Trend.WARMER -> "▲ Warmer"
                                Trend.COLDER -> "▼ Colder"
                                Trend.STEADY -> "• Steady"
                            },
                            trendColor
                        )
                    }
                    Spacer(Modifier.padding(top = 8.dp))
                    RssiChart(points = history.toList(), nowMs = System.currentTimeMillis() + tick * 0L)
                }
            }

            latestRssi?.let { DeviceProximityRadar(rssi = it) }

            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Audio finder", style = MaterialTheme.typography.titleSmall)
                        Text("Beeps higher as you get closer — keep your eyes free", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = audioOn, onCheckedChange = { audioOn = it; if (!it) stopTone() })
                }
            }

            if (favorite != null && favorite.lat != null && favorite.lon != null) {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Last seen location", style = MaterialTheme.typography.titleSmall)
                            Text(
                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(favorite.lastSeenMs)),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedButton(onClick = {
                            onOpenMap(favorite.lat, favorite.lon, favorite.nickname ?: device?.displayName ?: address)
                        }) { Text("Open map") }
                    }
                }
            }
        }
    }
}

private fun ringHint(type: TrackerType): String = when (type) {
    TrackerType.TILE ->
        "Tiles only ring for their owner's Tile account. Blue Pulse sends the industry \"play sound\" command, " +
            "which some trackers accept. If yours stays quiet, follow the arrow and the audio finder. " +
            "If it's your own Tile, you can also ring it from the Tile app."
    TrackerType.KEY_FINDER ->
        "Key finders ring when asked over Bluetooth, unless another phone is connected to it. It rings for ${com.stpaulmesh.bluepulse.data.KeyFinders.RING_SECONDS} seconds."
    else -> "Most trackers only ring when they're away from their owner. If it stays quiet, follow the arrow."
}

private fun directionHint(fix: DirectionFix?, heading: Float?, sweeping: Boolean): String {
    if (fix == null || heading == null) return if (sweeping) "Turn slowly…" else "Tap Start sweep"
    if (fix.confidence == DirectionConfidence.NONE) return "Keep turning… ${(fix.coverage * 100).roundToInt()}% of the circle"
    val d = DirectionEstimator.delta(heading, fix.bearingDeg)
    return when {
        abs(d) <= 15 -> "Straight ahead"
        abs(d) >= 165 -> "Behind you — turn around"
        d > 0 -> "Turn right ${d.roundToInt()}°"
        else -> "Turn left ${(-d).roundToInt()}°"
    }
}

/** Compass-style arrow pointing toward the strongest signal, with the swept part of the circle shaded. */
@Composable
fun DirectionPointer(fix: DirectionFix?, heading: Float?, covered: BooleanArray) {
    val target = if (fix != null && heading != null) DirectionEstimator.delta(heading, fix.bearingDeg) else 0f
    val angle = remember { Animatable(0f) }
    LaunchedEffect(target) {
        // Take the short way round instead of spinning through 360°.
        angle.animateTo(angle.value + DirectionEstimator.delta(angle.value, target), tween(350))
    }
    val ring = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    val sweep = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val arrowColor = when (fix?.confidence) {
        DirectionConfidence.HIGH -> LevelLow
        DirectionConfidence.MEDIUM -> LevelMedium
        DirectionConfidence.LOW -> LevelHigh
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    }
    val h = heading ?: 0f

    Box(Modifier.size(240.dp).padding(8.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(ring, r, c, style = Stroke(width = 2.dp.toPx()))
            // Swept sectors are fixed to the world, so they rotate as you turn.
            val binDeg = 360f / covered.size
            val inset = 10.dp.toPx()
            covered.forEachIndexed { i, done ->
                if (done) {
                    drawArc(
                        color = sweep,
                        startAngle = -90f + i * binDeg - h,
                        sweepAngle = binDeg,
                        useCenter = false,
                        topLeft = Offset(c.x - r + inset, c.y - r + inset),
                        size = Size((r - inset) * 2, (r - inset) * 2),
                        style = Stroke(width = 12.dp.toPx())
                    )
                }
            }
            // "Ahead" tick at the top
            drawLine(ring, Offset(c.x, c.y - r), Offset(c.x, c.y - r + 14.dp.toPx()), strokeWidth = 3.dp.toPx())
            rotate(angle.value, c) {
                val tip = Offset(c.x, c.y - r * 0.72f)
                val path = Path().apply {
                    moveTo(tip.x, tip.y)
                    lineTo(c.x + r * 0.2f, c.y + r * 0.05f)
                    lineTo(c.x + r * 0.07f, c.y + r * 0.05f)
                    lineTo(c.x + r * 0.07f, c.y + r * 0.45f)
                    lineTo(c.x - r * 0.07f, c.y + r * 0.45f)
                    lineTo(c.x - r * 0.07f, c.y + r * 0.05f)
                    lineTo(c.x - r * 0.2f, c.y + r * 0.05f)
                    close()
                }
                drawPath(path, arrowColor)
            }
            drawCircle(Color.White.copy(alpha = 0.8f), 5.dp.toPx(), c)
        }
    }
    Spacer(Modifier.width(1.dp))
}
