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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.unit.dp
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
    onStart: (String) -> Unit,
    onStop: () -> Unit,
    bottomBar: @Composable () -> Unit
) {
    var uuid by rememberSaveable { mutableStateOf(DEFAULT_BEACON_UUID) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Virtual Peripheral") }) },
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
                "Turn this phone into a test Bluetooth LE beacon that other scanners can see — " +
                    "Blue Pulse on Windows, a mesh node, or any BLE app. Handy for checking range and antenna placement.",
                style = MaterialTheme.typography.bodyMedium
            )

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Advertises as", style = MaterialTheme.typography.labelMedium)
                    Text(phoneName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "(your phone's Bluetooth name — change it in Android's Bluetooth settings)",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            OutlinedTextField(
                value = uuid,
                onValueChange = { uuid = it },
                label = { Text("Service UUID") },
                textStyle = MonoStyle,
                singleLine = true,
                enabled = !status.active,
                modifier = Modifier.fillMaxWidth()
            )
            Row {
                TextButton(onClick = { uuid = UUID.randomUUID().toString().uppercase() }, enabled = !status.active) {
                    Text("Random UUID")
                }
                TextButton(onClick = { uuid = DEFAULT_BEACON_UUID }, enabled = !status.active) {
                    Text("Reset")
                }
            }

            Button(
                onClick = { if (status.active) onStop() else onStart(uuid) },
                modifier = Modifier.fillMaxWidth(),
                colors = if (status.active) {
                    ButtonDefaults.buttonColors(containerColor = LevelSevere, contentColor = Color.White)
                } else ButtonDefaults.buttonColors()
            ) {
                Text(if (status.active) "Stop Beacon" else "Start Beacon")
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
