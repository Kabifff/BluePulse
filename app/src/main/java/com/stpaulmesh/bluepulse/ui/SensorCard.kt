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
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.text.util.LocalePreferences
import com.stpaulmesh.bluepulse.decoder.SensorReading
import com.stpaulmesh.bluepulse.decoder.SensorValue
import com.stpaulmesh.bluepulse.domain.shortAgo

/** The phone's own temperature unit: its regional preference if set (Android 14), else what its region uses. */
@Composable
fun usesFahrenheit(): Boolean {
    val locales = LocalConfiguration.current.locales
    return remember(locales) { LocalePreferences.getTemperatureUnit() == LocalePreferences.TemperatureUnit.FAHRENHEIT }
}

/** What a sensor measured: temperature and humidity large, everything else as a list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SensorCard(reading: SensorReading, lastSeenMs: Long) {
    val fahrenheit = usesFahrenheit()
    val (large, rest) = reading.values.partition { it.unit == SensorValue.CELSIUS || it.label.startsWith("Humidity") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(reading.title, style = MaterialTheme.typography.titleMedium)
            if (large.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    large.forEach { v ->
                        Column(Modifier.semantics(mergeDescendants = true) {}) {
                            Text(v.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(v.format(fahrenheit), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            rest.forEach { v ->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(v.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(
                        v.format(fahrenheit), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.End, modifier = Modifier.weight(1f)
                    )
                }
            }
            if (reading.encrypted) {
                Text(
                    if (reading.values.isEmpty()) "This sensor encrypts its readings, so only its own app, or a hub that has its key, can show them."
                    else "Some of this sensor's packets are encrypted, so there may be readings Blue Pulse can't show.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else if (reading.values.isEmpty()) {
                Text("Nothing to report right now.", style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                "Heard ${shortAgo(System.currentTimeMillis() - lastSeenMs)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
