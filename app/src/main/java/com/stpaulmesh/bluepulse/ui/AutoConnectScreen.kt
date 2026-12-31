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

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.PairedDeviceInfo
import kotlin.math.roundToInt

/** Connect your audio devices in your order of preference, with retries. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoConnectScreen(
    paired: List<PairedDeviceInfo>,
    order: List<String>,
    waitSec: Int,
    rounds: Int,
    preferHigher: Boolean,
    onBluetoothOn: Boolean,
    status: String?,
    running: Boolean,
    onOrderChange: (List<String>) -> Unit,
    onWaitChange: (Int) -> Unit,
    onRoundsChange: (Int) -> Unit,
    onPreferHigherChange: (Boolean) -> Unit,
    onBluetoothOnChange: (Boolean) -> Unit,
    onRun: () -> Unit,
    onCancel: () -> Unit,
    onLoadDevices: () -> Unit,
    onBack: () -> Unit
) {
    LaunchedEffect(Unit) { onLoadDevices() }
    val byAddress = paired.associateBy { it.address }
    // Your list first (in order), then other paired audio devices to add.
    val chosen = order.mapNotNull { byAddress[it] }
    val others = paired.filter { it.isAudio && it.address !in order }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Auto-connect audio") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp, padding.calculateTopPadding() + 8.dp, 16.dp, padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(status ?: "Blue Pulse tries your devices from the top until one connects.", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (running) OutlinedButton(onClick = onCancel) { Text("Stop") }
                            else Button(onClick = onRun, enabled = chosen.isNotEmpty()) { Text("Connect now") }
                        }
                        Text(
                            "Tip: add the \"Connect audio\" tile to Quick Settings to do this in one tap.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item { Text("Your devices, most wanted first (${chosen.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading()) }
            if (chosen.isEmpty()) {
                item {
                    Text(
                        "Tick the headphones, speakers or car you want below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(chosen, key = { "c-" + it.address }) { d ->
                val i = chosen.indexOf(d)
                DeviceRow(d, checked = true, onCheck = { onOrderChange(order - d.address) }) {
                    IconButton(onClick = { onOrderChange(order.swap(d.address, chosen[i - 1].address)) }, enabled = i > 0) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
                    }
                    IconButton(onClick = { onOrderChange(order.swap(d.address, chosen[i + 1].address)) }, enabled = i < chosen.size - 1) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
                    }
                }
            }
            if (others.isNotEmpty()) item { Text("Other paired audio devices", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading()) }
            items(others, key = { "o-" + it.address }) { d ->
                DeviceRow(d, checked = false, onCheck = { onOrderChange(order + d.address) }) {}
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        var wait by remember(waitSec) { mutableFloatStateOf(waitSec.toFloat()) }
                        Text("Wait ${wait.roundToInt()} s for each device", style = MaterialTheme.typography.titleSmall)
                        Slider(wait, { wait = it }, onValueChangeFinished = { onWaitChange(wait.roundToInt()) }, valueRange = 3f..30f,
                            modifier = Modifier.semantics { contentDescription = "Wait for each device"; stateDescription = "${wait.roundToInt()} seconds" })
                        var r by remember(rounds) { mutableFloatStateOf(rounds.toFloat()) }
                        Text("Go through the list ${r.roundToInt()} time(s)", style = MaterialTheme.typography.titleSmall)
                        Slider(r, { r = it }, onValueChangeFinished = { onRoundsChange(r.roundToInt()) }, valueRange = 1f..5f, steps = 3,
                            modifier = Modifier.semantics { contentDescription = "Times through the list"; stateDescription = "${r.roundToInt()}" })
                        ToggleRow(
                            "Switch to a higher device",
                            "If a device lower on the list is connected, still try the ones above it.",
                            preferHigher, onPreferHigherChange
                        )
                        ToggleRow(
                            "When Bluetooth turns on",
                            "Connect your list when you switch Bluetooth on. Works while Blue Pulse is running " +
                                "(for example while monitoring); Android doesn't tell closed apps.",
                            onBluetoothOn, onBluetoothOnChange
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(d: PairedDeviceInfo, checked: Boolean, onCheck: () -> Unit, trailing: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = { onCheck() })
            Column(Modifier.weight(1f)) {
                Text(d.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    if (d.profiles.isNotEmpty()) "Connected • ${d.profiles.joinToString()}" else d.category,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            trailing()
        }
    }
}

/** Swaps two devices. The saved order can also hold unpaired ones, which the screen doesn't show and which keep their place. */
internal fun List<String>.swap(a: String, b: String): List<String> = map { if (it == a) b else if (it == b) a else it }
