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

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.advertiser.BeaconConfig
import com.stpaulmesh.bluepulse.advertiser.BeaconFormat
import com.stpaulmesh.bluepulse.ui.theme.LevelLow
import com.stpaulmesh.bluepulse.ui.theme.LevelSevere
import com.stpaulmesh.bluepulse.ui.theme.MonoStyle
import java.util.UUID

const val DEFAULT_BEACON_UUID = "B1E0B0F0-2026-4C50-9B1E-505553450001"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeaconScreen(
    status: BeaconStatus,
    phoneName: String,
    onStart: (BeaconConfig) -> Unit,
    onError: (String) -> Unit,
    onStop: () -> Unit,
    bottomBar: @Composable () -> Unit,
    /** Shown as a back arrow when the screen is opened from Tools. */
    onBack: (() -> Unit)? = null
) {
    var format by rememberSaveable { mutableStateOf(BeaconFormat.CUSTOM) }
    var uuid by rememberSaveable { mutableStateOf(DEFAULT_BEACON_UUID) }
    var major by rememberSaveable { mutableStateOf("1") }
    var minor by rememberSaveable { mutableStateOf("1") }
    var power by rememberSaveable { mutableStateOf("-59") }
    var url by rememberSaveable { mutableStateOf("https://stpaulmesh.com") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Virtual Peripheral & Beacons") },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = bottomBar
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Turn this phone into a test Bluetooth LE device or beacon that other scanners can see — " +
                    "Blue Pulse on Windows, a mesh node, or any BLE app. Handy for checking range and antenna placement.",
                style = MaterialTheme.typography.bodyMedium
            )

            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BeaconFormat.entries.forEach { f ->
                    FilterChip(selected = format == f, onClick = { if (!status.active) format = f }, label = { Text(f.label) })
                }
            }

            if (format == BeaconFormat.CUSTOM) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Advertises as", style = MaterialTheme.typography.labelMedium)
                        Text(phoneName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("(your phone's Bluetooth name — change it in Android's Bluetooth settings)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (format != BeaconFormat.EDDYSTONE_URL) {
                OutlinedTextField(
                    value = uuid,
                    onValueChange = { uuid = it },
                    label = {
                        Text(
                            when (format) {
                                BeaconFormat.EDDYSTONE_UID -> "Namespace + instance (as a UUID)"
                                BeaconFormat.CUSTOM -> "Service UUID"
                                else -> "Proximity UUID"
                            }
                        )
                    },
                    textStyle = MonoStyle,
                    singleLine = true,
                    enabled = !status.active,
                    modifier = Modifier.fillMaxWidth()
                )
                Row {
                    TextButton(onClick = { uuid = UUID.randomUUID().toString().uppercase() }, enabled = !status.active) { Text("Random UUID") }
                    TextButton(onClick = { uuid = DEFAULT_BEACON_UUID }, enabled = !status.active) { Text("Reset") }
                }
            } else {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL (keep it short)") },
                    singleLine = true,
                    enabled = !status.active,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (format == BeaconFormat.IBEACON || format == BeaconFormat.ALTBEACON) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(major, { major = it }, label = { Text("Major") }, singleLine = true, enabled = !status.active,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    OutlinedTextField(minor, { minor = it }, label = { Text("Minor") }, singleLine = true, enabled = !status.active,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                }
            }
            if (format != BeaconFormat.CUSTOM) {
                OutlinedTextField(
                    power, { power = it },
                    label = { Text(if (format.name.startsWith("EDDYSTONE")) "Tx power at 0 m (dBm)" else "Measured power at 1 m (dBm)") },
                    singleLine = true, enabled = !status.active,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    if (status.active) {
                        onStop()
                    } else {
                        val parsedUuid = runCatching { UUID.fromString(uuid.trim()) }.getOrNull()
                        // Fields this format doesn't show keep their defaults, whatever was typed in them.
                        val hasMajorMinor = format == BeaconFormat.IBEACON || format == BeaconFormat.ALTBEACON
                        val maj = if (hasMajorMinor) major.trim().toIntOrNull() else 1
                        val min = if (hasMajorMinor) minor.trim().toIntOrNull() else 1
                        val pwr = if (format != BeaconFormat.CUSTOM) power.trim().toIntOrNull() else -59
                        when {
                            format != BeaconFormat.EDDYSTONE_URL && parsedUuid == null ->
                                onError("That isn't a valid UUID (format: 8-4-4-4-12 hex digits).")
                            maj == null || min == null || pwr == null -> onError(if (hasMajorMinor) "Major, minor and power must be numbers." else "Power must be a number.")
                            else -> onStart(
                                BeaconConfig(format, parsedUuid ?: UUID.fromString(DEFAULT_BEACON_UUID), maj, min, pwr, url.trim())
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = if (status.active) {
                    ButtonDefaults.buttonColors(containerColor = LevelSevere, contentColor = Color.White)
                } else ButtonDefaults.buttonColors()
            ) {
                Text(if (status.active) "Stop" else "Start ${format.label}")
            }

            status.message?.let {
                Text(
                    it,
                    color = if (status.active) LevelLow else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
