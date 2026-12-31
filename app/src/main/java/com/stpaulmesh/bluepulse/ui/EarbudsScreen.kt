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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.domain.EarbudsReading
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.LevelMedium

/** AirPods / Beats: each earbud's and the case's battery, in-ear state, popup and ear detection. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EarbudsScreen(
    reading: EarbudsReading?,
    connectedName: String?,
    popupOn: Boolean,
    earDetectionOn: Boolean,
    onPopupChange: (Boolean) -> Unit,
    onEarDetectionChange: (Boolean) -> Unit,
    /** Looks for earbuds while this screen is open. */
    onStartLooking: () -> Unit,
    onStopLooking: () -> Unit,
    onBack: () -> Unit
) {
    DisposableEffect(Unit) {
        onStartLooking()
        onDispose { onStopLooking() }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Earbuds") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(connectedName ?: reading?.model ?: "Looking for AirPods or Beats…", style = MaterialTheme.typography.titleMedium)
                    if (reading == null) {
                        Text(
                            "Open the case next to the phone, or put the earbuds in. Blue Pulse reads the battery from the " +
                                "messages they broadcast, so they don't need to be connected.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        if (connectedName != null && reading.model != connectedName) {
                            Text(reading.model, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (reading.isHeadphones) {
                            BatteryRow("Headphones", reading.left ?: reading.right, reading.leftCharging || reading.rightCharging, null)
                        } else {
                            BatteryRow("Left", reading.left, reading.leftCharging, reading.leftInEar)
                            BatteryRow("Right", reading.right, reading.rightCharging, reading.rightInEar)
                            BatteryRow("Case", reading.case, reading.caseCharging, null)
                        }
                        Text(
                            "Signal ${reading.rssi} dBm. Batteries are reported in steps of 10%.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ToggleRow(
                        "Battery popup",
                        "When your AirPods or Beats connect, show each earbud's and the case's battery in a notification.",
                        popupOn, onPopupChange
                    )
                    ToggleRow(
                        "Ear detection",
                        "Pause what's playing when you take an earbud out, and carry on when you put it back. " +
                            "Works with the app closed while the earbuds are connected.",
                        earDetectionOn, onEarDetectionChange
                    )
                }
            }

            Text(
                "AirPods change their Bluetooth address every few minutes, so Blue Pulse can't tell your pair from " +
                    "someone else's by address. It follows the strongest signal nearby, which is almost always the pair " +
                    "in your ears or in your hand. Ear detection needs earbuds with ear sensors (AirPods 2nd gen or later, " +
                    "AirPods Pro, most Beats earbuds). Other earbuds (Galaxy Buds, Pixel Buds) show their overall battery " +
                    "under Paired devices.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BatteryRow(label: String, level: Int?, charging: Boolean, inEar: Boolean?) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            val extra = listOfNotNull(if (charging) "charging" else null, if (inEar == true) "in ear" else null).joinToString(" · ")
            Text(
                (level?.let { "$it%" } ?: "—") + if (extra.isNotEmpty()) "  ($extra)" else "",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        LinearProgressIndicator(
            progress = { (level ?: 0) / 100f },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            color = when {
                level == null -> MaterialTheme.colorScheme.outline
                level <= 20 -> LevelHigh
                level <= 40 -> LevelMedium
                else -> LevelLow
            }
        )
    }
}

/** A title, a short explanation and a switch. */
@Composable
internal fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.switchRow(checked, onChange), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
