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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.stpaulmesh.bluepulse.audio.FinderVibrator
import com.stpaulmesh.bluepulse.data.RssiPoint
import com.stpaulmesh.bluepulse.domain.DirectionConfidence
import com.stpaulmesh.bluepulse.domain.DirectionEstimator
import com.stpaulmesh.bluepulse.domain.DirectionFix
import com.stpaulmesh.bluepulse.domain.SignalTrend
import com.stpaulmesh.bluepulse.domain.Trend
import com.stpaulmesh.bluepulse.domain.VibrationPulse
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.LevelMedium
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter

private const val BINS = 24
private const val MAX_POINTS = 600

/** What both finders (Bluetooth and Wi-Fi) keep while you look for something: sweep, trend and signal history. */
@Stable
internal class SignalFinderState(val sensor: HeadingSensor, val vibrator: FinderVibrator, initialHistory: List<RssiPoint>, initialRssi: Int?, heardMs: Long) {
    private val estimator = DirectionEstimator(binCount = BINS)
    private val trend = SignalTrend()

    var sweeping by mutableStateOf(false)
    var audioOn by mutableStateOf(false)
    var vibrateOn by mutableStateOf(false)
    var fix by mutableStateOf<DirectionFix?>(null)
        private set
    var covered by mutableStateOf(BooleanArray(BINS))
        private set
    var latestRssi by mutableStateOf(initialRssi)
        private set
    var trendNow by mutableStateOf(Trend.STEADY)
        private set
    var lastHeardMs by mutableLongStateOf(heardMs)
    /** Moves on twice a second, so the graph and "not heard for" keep up without new readings. */
    var nowMs by mutableLongStateOf(System.currentTimeMillis())
        private set
    val history = mutableStateListOf<RssiPoint>().apply { addAll(initialHistory) }

    fun add(s: RssiPoint) {
        latestRssi = s.rssi
        lastHeardMs = s.timeMs
        trend.add(s.timeMs, s.rssi)
        history.add(s)
        while (history.size > MAX_POINTS) history.removeAt(0)
        val h = sensor.heading.value
        if (sweeping && h != null) {
            estimator.addSample(h, s.rssi)
            fix = estimator.estimate()
            covered = estimator.coveredBins()
        }
    }

    fun tick() {
        nowMs = System.currentTimeMillis()
        trendNow = trend.trend(nowMs)
    }

    fun startSweep() {
        estimator.reset()
        fix = null
        covered = BooleanArray(BINS)
        sweeping = true
    }
}

/**
 * Follows [key]'s readings from [samples] while the screen is open, with the compass, the beeps and the vibration.
 * The vibration stops when there's no reading for [staleAfterMs].
 */
@Composable
internal fun rememberSignalFinder(
    key: String,
    samples: Flow<RssiPoint>,
    initialHistory: () -> List<RssiPoint>,
    initialRssi: Int?,
    playTone: (Int) -> Unit,
    stopTone: () -> Unit,
    heardMs: Long = System.currentTimeMillis(),
    staleAfterMs: Long = VibrationPulse.STALE_MS
): SignalFinderState {
    val context = LocalContext.current
    val finder = remember { SignalFinderState(HeadingSensor(context), FinderVibrator(context), initialHistory(), initialRssi, heardMs) }

    // Sensors on while this screen is visible; keep portrait so the arrow matches the screen.
    DisposableEffect(Unit) {
        finder.sensor.start()
        val activity = context as? Activity
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose {
            finder.sensor.stop()
            stopTone()
            if (activity != null && previous != null) activity.requestedOrientation = previous
        }
    }
    LaunchedEffect(key) { samples.filter { it.address == key }.collect { finder.add(it) } }
    LaunchedEffect(Unit) {
        while (true) {
            finder.tick()
            delay(500)
        }
    }
    LaunchedEffect(finder.audioOn) {
        if (!finder.audioOn) stopTone()
        while (finder.audioOn) {
            finder.latestRssi?.let(playTone)
            delay(700)
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(finder.vibrateOn, lifecycle) {
        if (!finder.vibrateOn) return@LaunchedEffect
        // Only while the finder is on screen: a phone that keeps buzzing after you've left the app is a nuisance.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                while (true) {
                    val level = VibrationPulse.level(finder.history, System.currentTimeMillis(), staleAfterMs)
                    if (level != null) finder.vibrator.buzz(VibrationPulse.BUZZ_MS)
                    delay(level?.let(VibrationPulse::intervalMs) ?: 500)
                }
            } finally {
                finder.vibrator.stop()
            }
        }
    }
    // The vibration needs the finder on screen, so don't let the display time out under it.
    val view = LocalView.current
    DisposableEffect(finder.vibrateOn) {
        if (finder.vibrateOn) view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    return finder
}

/** The frame both finders share: title, back arrow and a scrolling column of cards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FinderScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** The direction pointer, the signal with its distance and trend, the radar and the audio and vibration finders. */
@Composable
internal fun SignalFinderCards(finder: SignalFinderState, distance: (Int) -> String) {
    DirectionCard(finder)
    SignalCard(finder, distance)
    finder.latestRssi?.let { DeviceProximityRadar(rssi = it) }
    EyesFreeCard(finder)
}

@Composable
private fun DirectionCard(finder: SignalFinderState) {
    val heading by finder.sensor.heading.collectAsStateWithLifecycle()
    val fix = finder.fix
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Direction", style = MaterialTheme.typography.titleMedium)
            if (!finder.sensor.available) {
                Text(
                    "This phone has no compass/rotation sensor, so the direction pointer can't work. Use Warmer/Colder below.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            } else {
                DirectionPointer(fix = fix, heading = heading, covered = finder.covered)
                Text(directionHint(fix, heading, finder.sweeping), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
                    Button(onClick = finder::startSweep) { Text(if (fix == null) "Start sweep" else "New sweep") }
                    if (finder.sweeping) OutlinedButton(onClick = { finder.sweeping = false }) { Text("Hold arrow") }
                    else if (fix != null) OutlinedButton(onClick = { finder.sweeping = true }) { Text("Keep refining") }
                }
            }
        }
    }
}

@Composable
private fun SignalCard(finder: SignalFinderState, distance: (Int) -> String) {
    val rssi = finder.latestRssi
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(rssi?.let { "$it dBm" } ?: "No signal yet", style = MaterialTheme.typography.headlineMedium)
                    rssi?.let { Text(distance(it), style = MaterialTheme.typography.bodyMedium) }
                }
                val trendColor = when (finder.trendNow) {
                    Trend.WARMER -> LevelHigh
                    Trend.COLDER -> MaterialTheme.colorScheme.primary
                    Trend.STEADY -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Badge(
                    when (finder.trendNow) {
                        Trend.WARMER -> "▲ Warmer"
                        Trend.COLDER -> "▼ Colder"
                        Trend.STEADY -> "• Steady"
                    },
                    trendColor
                )
            }
            Spacer(Modifier.padding(top = 8.dp))
            RssiChart(points = finder.history.toList(), nowMs = finder.nowMs)
        }
    }
}

@Composable
private fun EyesFreeCard(finder: SignalFinderState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FinderSwitch("Audio finder", "Beeps higher as you get closer — keep your eyes free", finder.audioOn) { finder.audioOn = it }
            if (finder.vibrator.available) {
                FinderSwitch(
                    "Vibration finder",
                    "Buzzes faster as you get closer, and stops if the signal is lost. Keeps the screen on.",
                    finder.vibrateOn
                ) { finder.vibrateOn = it }
            }
        }
    }
}

@Composable
private fun FinderSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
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
