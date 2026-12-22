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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.AdapterFact
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.LevelLow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdapterInfoScreen(
    readFacts: () -> List<AdapterFact>,
    onBack: () -> Unit,
    onShare: (String) -> Unit,
    onOpenBluetoothSettings: () -> Unit
) {
    var facts by remember { mutableStateOf(readFacts()) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bluetooth chip info") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = { IconButton(onClick = { facts = readFacts() }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") } }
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
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    facts.forEachIndexed { i, f ->
                        if (i > 0) HorizontalDivider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(f.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                f.value,
                                Modifier.weight(1f),
                                textAlign = TextAlign.End,
                                style = MaterialTheme.typography.bodyMedium,
                                color = when (f.supported) {
                                    true -> LevelLow
                                    false -> LevelHigh
                                    null -> MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            }
            Text(
                "Android doesn't report the chip's Bluetooth version directly; Blue Pulse estimates it from the features above.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onShare(facts.joinToString("\n") { "${it.label}: ${it.value}" }) }) { Text("Share report") }
                OutlinedButton(onClick = onOpenBluetoothSettings) { Text("Bluetooth settings") }
            }
        }
    }
}
