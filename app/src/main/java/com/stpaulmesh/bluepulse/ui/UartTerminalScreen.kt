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

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.data.GattInspectorRepository
import com.stpaulmesh.bluepulse.data.Macro
import com.stpaulmesh.bluepulse.data.SerialTextBuffer
import com.stpaulmesh.bluepulse.decoder.hexToBytesOrNull
import com.stpaulmesh.bluepulse.ui.theme.MonoStyle
import kotlinx.coroutines.delay

private val NUMBER = Regex("-?\\d+(?:\\.\\d+)?")

/** Serial terminal over BLE (Nordic UART, HM-10, Microchip). */
@Composable
fun UartTerminalScreen(
    gatt: GattInspectorRepository,
    title: String,
    macros: List<Macro>,
    onEditMacro: (Int, Macro?) -> Unit,
    onShareLog: (String) -> Unit,
    onBack: () -> Unit
) {
    val profile by gatt.uartProfile.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { gatt.startUart() }
    SerialTerminalScreen(
        title = "Terminal — $title",
        status = profile?.name ?: "No serial service found",
        ready = profile != null,
        buffer = gatt.uartBuffer,
        macros = macros,
        onEditMacro = onEditMacro,
        onSend = { gatt.sendUartBytes(it) },
        onShareLog = onShareLog,
        onBack = onBack
    )
}

/**
 * A serial terminal: scroll-back, input with line endings or hex, saved macro buttons with
 * auto-repeat, timestamps, local echo, hex view, a live plotter and log sharing.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SerialTerminalScreen(
    title: String,
    status: String,
    ready: Boolean,
    buffer: SerialTextBuffer,
    macros: List<Macro>,
    onEditMacro: (Int, Macro?) -> Unit,
    onSend: (ByteArray) -> Unit,
    onShareLog: (String) -> Unit,
    onBack: () -> Unit,
    extraActions: @Composable () -> Unit = {}
) {
    val text by buffer.text.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    var lineEnding by remember { mutableStateOf("\n") }
    var plot by remember { mutableStateOf(false) }
    var hexSend by remember { mutableStateOf(false) }
    var hexView by remember { mutableStateOf(buffer.hexView) }
    var timestamps by remember { mutableStateOf(buffer.timestamps) }
    var echo by remember { mutableStateOf(true) }
    var repeatMs by remember { mutableStateOf<Long?>(null) }
    var lastMacro by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var inputError by remember { mutableStateOf<String?>(null) }
    val series = remember { List(3) { mutableStateListOf<Float>() } }
    val scroll = rememberScrollState()

    fun send(value: String, asHex: Boolean, label: String? = null) {
        val bytes = if (asHex) value.hexToBytesOrNull() else (value + lineEnding).toByteArray(Charsets.UTF_8)
        if (bytes == null) {
            inputError = "Not valid hex (example: 41 42 0D 0A)"
            return
        }
        inputError = null
        onSend(bytes)
        if (echo) buffer.appendLocal("> " + (label ?: if (asHex) value.uppercase() else value))
    }

    LaunchedEffect(Unit) {
        buffer.lines.collect { line ->
            NUMBER.findAll(line).take(3).forEachIndexed { i, m ->
                m.value.toFloatOrNull()?.let {
                    series[i].add(it)
                    if (series[i].size > 120) series[i].removeAt(0)
                }
            }
        }
    }
    // Not keyed on the text: it stops growing once the log is full, and is laid out after this runs.
    LaunchedEffect(scroll.maxValue) { scroll.animateScrollTo(scroll.maxValue) }
    val latestSend by rememberUpdatedState<(String, Boolean, String?) -> Unit>({ v, h, l -> send(v, h, l) })
    val latestMacros by rememberUpdatedState(macros)
    LaunchedEffect(repeatMs, lastMacro, ready) {
        val every = repeatMs ?: return@LaunchedEffect
        val index = lastMacro ?: return@LaunchedEffect
        while (ready) {
            delay(every)
            latestMacros.getOrNull(index)?.takeIf { it.value.isNotEmpty() }?.let { latestSend(it.value, it.hex, it.label.ifBlank { null }) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = {
                    extraActions()
                    IconButton(onClick = { onShareLog(text) }, enabled = text.isNotEmpty()) {
                        Icon(Icons.Filled.Share, contentDescription = "Share log")
                    }
                    IconButton(onClick = {
                        buffer.clear()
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
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(status, style = MaterialTheme.typography.labelMedium)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(selected = plot, onClick = { plot = !plot }, label = { Text("Plotter") })
                FilterChip(selected = timestamps, onClick = { timestamps = !timestamps; buffer.timestamps = timestamps }, label = { Text("Time") })
                FilterChip(selected = hexView, onClick = { hexView = !hexView; buffer.hexView = hexView }, label = { Text("Hex view") })
                FilterChip(selected = hexSend, onClick = { hexSend = !hexSend }, label = { Text("Hex send") })
                FilterChip(selected = echo, onClick = { echo = !echo }, label = { Text("Echo") })
                if (!hexSend) {
                    listOf("" to "No EOL", "\n" to "LF", "\r" to "CR", "\r\n" to "CR+LF").forEach { (v, l) ->
                        FilterChip(selected = lineEnding == v, onClick = { lineEnding = v }, label = { Text(l) })
                    }
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                macros.forEachIndexed { i, m ->
                    val label = m.label.ifBlank { if (m.value.isBlank()) "M${i + 1} +" else m.value.take(8) }
                    Card(
                        Modifier.combinedClickable(
                            onClick = {
                                if (m.value.isBlank()) editing = i
                                else if (ready) {
                                    lastMacro = i
                                    send(m.value, m.hex, m.label.ifBlank { null })
                                }
                            },
                            onLongClick = { editing = i }
                        )
                    ) {
                        Text(label, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
                AssistChip(
                    onClick = {
                        repeatMs = when (repeatMs) {
                            null -> 1_000L
                            1_000L -> 5_000L
                            5_000L -> 250L
                            else -> null
                        }
                    },
                    label = {
                        Text(
                            when (val r = repeatMs) {
                                null -> "Repeat off"
                                else -> "Repeat ${if (r >= 1000) "${r / 1000} s" else "$r ms"}"
                            }
                        )
                    }
                )
            }
            Text(
                "Tap a macro to send it, long-press to edit. Repeat re-sends the last macro.",
                style = MaterialTheme.typography.labelSmall
            )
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
                    onValueChange = { input = it; inputError = null },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    isError = inputError != null,
                    supportingText = inputError?.let { { Text(it) } },
                    placeholder = { Text(if (hexSend) "Hex bytes, e.g. 41 42 0D" else "Type a command") },
                    keyboardOptions = KeyboardOptions(keyboardType = if (hexSend) KeyboardType.Ascii else KeyboardType.Text)
                )
                Button(
                    onClick = {
                        send(input, hexSend)
                        if (inputError == null) input = ""
                    },
                    enabled = ready,
                    modifier = Modifier.padding(start = 8.dp)
                ) { Text("Send") }
            }
        }
    }

    editing?.let { index ->
        val current = macros.getOrNull(index) ?: Macro("", "")
        var label by remember(index) { mutableStateOf(current.label) }
        var value by remember(index) { mutableStateOf(current.value) }
        var hex by remember(index) { mutableStateOf(current.hex) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Macro M${index + 1}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Button label") }, singleLine = true)
                    OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text(if (hex) "Hex bytes" else "Text to send") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = hex, onCheckedChange = { hex = it })
                        Text("Send as hex bytes (no line ending added)")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onEditMacro(index, Macro(label.trim(), value, hex))
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { onEditMacro(index, null); editing = null }) { Text("Clear") }
                    TextButton(onClick = { editing = null }) { Text("Cancel") }
                }
            }
        )
    }
}
