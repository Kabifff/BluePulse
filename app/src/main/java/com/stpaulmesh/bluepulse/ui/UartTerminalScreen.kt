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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.data.GattInspectorRepository
import com.stpaulmesh.bluepulse.ui.theme.MonoStyle

private val NUMBER = Regex("-?\\d+(?:\\.\\d+)?")

/** Serial terminal over BLE (Nordic UART, HM-10, Microchip), with a live plotter for numeric output. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UartTerminalScreen(gatt: GattInspectorRepository, title: String, onBack: () -> Unit) {
    val text by gatt.uartText.collectAsStateWithLifecycle()
    val profile by gatt.uartProfile.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    var lineEnding by remember { mutableStateOf("\n") }
    var plot by remember { mutableStateOf(false) }
    val series = remember { List(3) { mutableStateListOf<Float>() } }
    val scroll = rememberScrollState()

    LaunchedEffect(Unit) { gatt.startUart() }
    LaunchedEffect(Unit) {
        gatt.uartLines.collect { line ->
            NUMBER.findAll(line).take(3).forEachIndexed { i, m ->
                m.value.toFloatOrNull()?.let {
                    series[i].add(it)
                    if (series[i].size > 120) series[i].removeAt(0)
                }
            }
        }
    }
    LaunchedEffect(text.length) { scroll.animateScrollTo(scroll.maxValue) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Terminal — $title") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = {
                        gatt.clearUart()
                        series.forEach { it.clear() }
                    }) { Icon(Icons.Filled.Delete, contentDescription = "Clear") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(profile?.name ?: "No serial service found", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = plot, onClick = { plot = !plot }, label = { Text("Plotter") })
                Text("Line end:", style = MaterialTheme.typography.bodySmall)
                listOf("" to "None", "\n" to "LF", "\r\n" to "CR+LF").forEach { (v, l) ->
                    FilterChip(selected = lineEnding == v, onClick = { lineEnding = v }, label = { Text(l) })
                }
            }
            if (plot) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(8.dp)) {
                        LineChart(series.map { it.toList() })
                        Text(
                            "Plots up to 3 numbers per received line (e.g. \"23.5,61,1012\").",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
            Card(Modifier.fillMaxWidth().weight(1f)) {
                SelectionContainer(Modifier.verticalScroll(scroll).padding(8.dp)) {
                    Text(text.ifEmpty { "Waiting for data…" }, style = MonoStyle)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Type a command") }
                )
                Button(
                    onClick = {
                        gatt.sendUart(input + lineEnding)
                        input = ""
                    },
                    enabled = profile != null,
                    modifier = Modifier.padding(start = 8.dp)
                ) { Text("Send") }
            }
        }
    }
}
