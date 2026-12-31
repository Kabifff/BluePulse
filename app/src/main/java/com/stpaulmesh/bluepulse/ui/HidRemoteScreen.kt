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

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.PairedDeviceInfo
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.hid.KeyboardLayout
import com.stpaulmesh.bluepulse.hid.HidDeviceController
import com.stpaulmesh.bluepulse.hid.HidReports
import com.stpaulmesh.bluepulse.hid.HidStatus
import kotlin.math.roundToInt

/** Phone as a Bluetooth keyboard, touchpad, presentation clicker and media remote. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HidRemoteScreen(
    status: HidStatus,
    controller: HidDeviceController,
    pairedDevices: List<PairedDeviceInfo>,
    layout: KeyboardLayout,
    onLayoutChange: (KeyboardLayout) -> Unit,
    onMakeDiscoverable: () -> Unit,
    onBack: () -> Unit
) {
    DisposableEffect(Unit) {
        controller.start()
        onDispose { controller.stop() }
    }
    LaunchedEffect(layout) { controller.layout = layout }
    val jiggling by controller.jiggling.collectAsStateWithLifecycle()
    var mode by remember { mutableIntStateOf(0) }
    val modes = listOf("Touchpad", "Keyboard", "Media", "Slides")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bluetooth remote") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!status.supported) {
                Text("The Bluetooth keyboard needs Android 9 or newer.")
                return@Column
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        if (status.connected) "Connected to ${status.hostName}" else if (status.registered) "Waiting for a computer" else "Starting…",
                        style = MaterialTheme.typography.titleMedium
                    )
                    status.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (status.connected) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                            OutlinedButton(onClick = controller::disconnect) { Text("Disconnect") }
                            Spacer(Modifier.weight(1f))
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                TextButton(onClick = { menu = true }) { Text(layout.label) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    KeyboardLayout.entries.forEach { l ->
                                        DropdownMenuItem(text = { Text(l.label) }, onClick = { onLayoutChange(l); menu = false })
                                    }
                                }
                            }
                        }
                        Row(Modifier.switchRow(jiggling, { controller.setJiggle(it) }), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Mouse jiggle", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Nudges the pointer every 30 s so the computer doesn't lock. Keep this screen open.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(checked = jiggling, onCheckedChange = null)
                        }
                    }
                }
            }

            if (!status.connected) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "On your computer, tablet or TV, open Bluetooth settings and add a device. " +
                            "Make this phone discoverable, then pick it from the list. Already paired? Connect directly:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = onMakeDiscoverable, enabled = status.registered) { Text("Make phone discoverable") }
                    pairedDevices.filter { it.category in HOST_CATEGORIES }.ifEmpty { pairedDevices }.forEach { d ->
                        OutlinedButton(
                            onClick = { controller.connectTo(d.address) },
                            enabled = status.registered,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Connect to ${d.name}") }
                    }
                }
                return@Column
            }

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = mode == i,
                        onClick = { mode = i },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size)
                    ) { Text(label) }
                }
            }
            when (mode) {
                0 -> Touchpad(controller, Modifier.weight(1f))
                1 -> KeyboardPanel(controller, layout)
                2 -> MediaPanel(controller)
                else -> SlidesPanel(controller)
            }
        }
    }
}

private val HOST_CATEGORIES = setOf("Computer", "Phone", "Audio / video", "Uncategorized", "Unknown")

@Composable
private fun Touchpad(controller: HidDeviceController, modifier: Modifier) {
    var sensitivity by remember { mutableFloatStateOf(1.6f) }
    var restX by remember { mutableFloatStateOf(0f) }
    var restY by remember { mutableFloatStateOf(0f) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f)) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { controller.click(1) }, onLongPress = { controller.click(2) })
                    }
                    .pointerInput(sensitivity) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            val x = drag.x * sensitivity + restX
                            val y = drag.y * sensitivity + restY
                            val dx = x.roundToInt()
                            val dy = y.roundToInt()
                            restX = x - dx
                            restY = y - dy
                            if (dx != 0 || dy != 0) controller.moveMouse(dx, dy)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Drag to move • tap to click • long-press to right-click", style = MaterialTheme.typography.bodySmall)
            }
            Box(
                Modifier
                    .padding(start = 8.dp)
                    .width(44.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(16.dp))
                    .pointerInput(Unit) {
                        var rest = 0f
                        detectDragGestures { change, drag ->
                            change.consume()
                            val v = -drag.y / 12f + rest
                            val steps = v.roundToInt()
                            rest = v - steps
                            if (steps != 0) controller.scroll(steps)
                        }
                    },
                contentAlignment = Alignment.Center
            ) { Text("⇕") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(onClick = { controller.click(1) }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Left") }
            FilledTonalButton(onClick = { controller.click(4) }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Middle") }
            FilledTonalButton(onClick = { controller.click(2) }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Right") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Speed", style = MaterialTheme.typography.bodySmall)
            androidx.compose.material3.Slider(
                value = sensitivity,
                onValueChange = { sensitivity = it },
                valueRange = 0.5f..4f,
                modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = "Pointer speed" }
            )
        }
    }
}

@Composable
private fun KeyboardPanel(controller: HidDeviceController, layout: KeyboardLayout) {
    var text by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Text to type on the computer") },
            minLines = 3
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { controller.typeText(text); text = "" }, enabled = text.isNotEmpty()) { Text("Type it") }
            OutlinedButton(onClick = { controller.typeText(text + "\n"); text = "" }, enabled = text.isNotEmpty()) { Text("Type + Enter") }
        }
        Text("Types for a ${layout.label} keyboard. Special keys:", style = MaterialTheme.typography.bodySmall)
        KeyRow(controller, listOf("Esc" to HidReports.KEY_ESCAPE, "Tab" to HidReports.KEY_TAB, "⌫" to HidReports.KEY_BACKSPACE, "Enter" to HidReports.KEY_ENTER))
        KeyRow(controller, listOf("←" to HidReports.KEY_LEFT, "↑" to HidReports.KEY_UP, "↓" to HidReports.KEY_DOWN, "→" to HidReports.KEY_RIGHT))
    }
}

@Composable
private fun KeyRow(controller: HidDeviceController, keys: List<Pair<String, Int>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        keys.forEach { (label, code) ->
            FilledTonalButton(onClick = { controller.pressKey(code) }, modifier = Modifier.weight(1f)) { Text(label) }
        }
    }
}

@Composable
private fun MediaPanel(controller: HidDeviceController) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            BigButton("⏮", Modifier.weight(1f)) { controller.mediaKey(HidReports.PREV_TRACK) }
            BigButton("⏯", Modifier.weight(1f)) { controller.mediaKey(HidReports.PLAY_PAUSE) }
            BigButton("⏭", Modifier.weight(1f)) { controller.mediaKey(HidReports.NEXT_TRACK) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            BigButton("Vol −", Modifier.weight(1f)) { controller.mediaKey(HidReports.VOLUME_DOWN) }
            BigButton("Mute", Modifier.weight(1f)) { controller.mediaKey(HidReports.MUTE) }
            BigButton("Vol +", Modifier.weight(1f)) { controller.mediaKey(HidReports.VOLUME_UP) }
        }
    }
}

@Composable
private fun SlidesPanel(controller: HidDeviceController) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            BigButton("◀ Back", Modifier.weight(1f).height(140.dp)) { controller.pressKey(HidReports.KEY_LEFT) }
            BigButton("Next ▶", Modifier.weight(1f).height(140.dp)) { controller.pressKey(HidReports.KEY_RIGHT) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            BigButton("Start (F5)", Modifier.weight(1f)) { controller.pressKey(HidReports.KEY_F5) }
            BigButton("End (Esc)", Modifier.weight(1f)) { controller.pressKey(HidReports.KEY_ESCAPE) }
        }
        Text("Works with PowerPoint, Keynote, Google Slides and PDF viewers.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun BigButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier.height(72.dp)) {
        Text(label, style = MaterialTheme.typography.titleLarge)
    }
}
