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

import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattService
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.GattConnectionState
import com.stpaulmesh.bluepulse.data.GattLogEntry
import com.stpaulmesh.bluepulse.data.UartProfile
import com.stpaulmesh.bluepulse.decoder.GattValueDecoder
import com.stpaulmesh.bluepulse.decoder.ValueFormat
import com.stpaulmesh.bluepulse.decoder.hexToBytesOrNull
import com.stpaulmesh.bluepulse.domain.AssignedNumbers
import com.stpaulmesh.bluepulse.ui.theme.LevelHigh
import com.stpaulmesh.bluepulse.ui.theme.MonoStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GattInspectorScreen(
    deviceAddress: String,
    deviceName: String?,
    connectionState: GattConnectionState,
    services: List<BluetoothGattService>,
    values: Map<String, ByteArray>,
    notifying: Set<String>,
    summary: List<Pair<String, String>>,
    mtu: Int,
    log: List<GattLogEntry>,
    uartProfile: UartProfile?,
    message: String?,
    onBackClick: () -> Unit,
    onReconnect: () -> Unit,
    onOpenUart: () -> Unit,
    onReadCharacteristic: (BluetoothGattCharacteristic) -> Unit,
    onWriteCharacteristic: (BluetoothGattCharacteristic, ByteArray) -> Unit,
    onNotify: (BluetoothGattCharacteristic, Boolean) -> Unit
) {
    var writeTarget by remember { mutableStateOf<BluetoothGattCharacteristic?>(null) }
    var format by remember { mutableStateOf(ValueFormat.AUTO) }
    var showLog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(deviceName ?: deviceAddress) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Link: ${connectionState.label}${if (connectionState == GattConnectionState.READY) " • MTU $mtu" else ""}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (connectionState == GattConnectionState.FAILED || connectionState == GattConnectionState.DISCONNECTED) {
                        OutlinedButton(onClick = onReconnect) { Text("Connect") }
                    }
                }
                if (connectionState == GattConnectionState.CONNECTING ||
                    connectionState == GattConnectionState.CONNECTED ||
                    connectionState == GattConnectionState.RECONNECTING
                ) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                }
                message?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
            }

            if (summary.isNotEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Device summary", style = MaterialTheme.typography.titleSmall, modifier = Modifier.asHeading())
                            summary.forEach { (k, v) ->
                                val low = k == "Battery" && (v.removeSuffix("%").toIntOrNull() ?: 100) <= 20
                                Text("$k: $v${if (low) "  ⚠ low battery" else ""}", color = if (low) LevelHigh else MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                    }
                }
            }

            uartProfile?.let { p ->
                item {
                    Button(onClick = onOpenUart, modifier = Modifier.fillMaxWidth()) { Text("Open serial terminal (${p.name})") }
                }
            }

            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Show values as:", style = MaterialTheme.typography.bodySmall)
                    ValueFormat.entries.forEach { f ->
                        FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.label) })
                    }
                }
            }

            item {
                Text(
                    text = "Discovered GATT Services (${services.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            items(services, key = { "${it.uuid}-${it.instanceId}" }) { service ->
                GattServiceCard(
                    service = service,
                    values = values,
                    notifying = notifying,
                    format = format,
                    onReadCharacteristic = onReadCharacteristic,
                    onWriteClick = { writeTarget = it },
                    onNotify = onNotify
                )
            }

            item {
                TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Hide event log" else "Show event log (${log.size})") }
            }
            if (showLog) {
                items(log.reversed()) { e ->
                    Text("${e.time}  ${e.text}", style = MonoStyle)
                }
            }
        }
    }

    writeTarget?.let { target ->
        WriteDialog(
            characteristic = target,
            onDismiss = { writeTarget = null },
            onWrite = { bytes ->
                onWriteCharacteristic(target, bytes)
                writeTarget = null
            }
        )
    }
}

@Composable
fun GattServiceCard(
    service: BluetoothGattService,
    values: Map<String, ByteArray>,
    notifying: Set<String>,
    format: ValueFormat,
    onReadCharacteristic: (BluetoothGattCharacteristic) -> Unit,
    onWriteClick: (BluetoothGattCharacteristic) -> Unit,
    onNotify: (BluetoothGattCharacteristic, Boolean) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val serviceName = AssignedNumbers.service(service.uuid.toString())

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(text = serviceName ?: "Unknown service", style = MaterialTheme.typography.bodyLarge)
            Text(service.uuid.toString().uppercase(), style = MaterialTheme.typography.bodySmall)
            Text(
                text = (if (service.type == BluetoothGattService.SERVICE_TYPE_PRIMARY) "Primary" else "Secondary") +
                    " • ${service.characteristics.size} characteristic(s) • tap to ${if (expanded) "collapse" else "expand"}",
                style = MaterialTheme.typography.bodySmall
            )

            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
                service.characteristics.forEach { characteristic ->
                    val props = characteristic.properties
                    val key = "${service.uuid}/${characteristic.uuid}"
                    val canRead = props and BluetoothGattCharacteristic.PROPERTY_READ != 0
                    val canWrite = props and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                        BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                    val canNotify = props and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or
                        BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                    val isOn = key in notifying
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(
                            AssignedNumbers.characteristic(characteristic.uuid.toString()) ?: "Characteristic",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(characteristic.uuid.toString().uppercase(), style = MaterialTheme.typography.bodySmall)
                        Text("Properties: ${getPropertiesString(props)}", style = MaterialTheme.typography.bodySmall)
                        if (characteristic.descriptors.isNotEmpty()) {
                            Text(
                                "Descriptors: " + characteristic.descriptors.joinToString(", ") {
                                    AssignedNumbers.descriptor(it.uuid.toString()) ?: GattValueDecoder.shortId(it.uuid.toString())
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        values[key]?.let { v ->
                            SelectionContainer {
                                Text("Value: ${GattValueDecoder.format(characteristic.uuid.toString(), v, format)}", style = MonoStyle)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            if (canRead) {
                                Button(onClick = { onReadCharacteristic(characteristic) }, modifier = Modifier.height(36.dp)) {
                                    Text("Read", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (canWrite) {
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(onClick = { onWriteClick(characteristic) }, modifier = Modifier.height(36.dp)) {
                                    Text("Write", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (canNotify) {
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(onClick = { onNotify(characteristic, !isOn) }, modifier = Modifier.height(36.dp)) {
                                    Text(if (isOn) "Stop notify" else "Notify", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WriteDialog(
    characteristic: BluetoothGattCharacteristic,
    onDismiss: () -> Unit,
    onWrite: (ByteArray) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var asText by remember { mutableStateOf(false) }
    val bytes = if (asText) text.toByteArray(Charsets.UTF_8).takeIf { it.isNotEmpty() } else text.hexToBytesOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Write to characteristic") },
        text = {
            Column {
                Text(
                    AssignedNumbers.characteristic(characteristic.uuid.toString()) ?: characteristic.uuid.toString(),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(if (asText) "Text (UTF-8)" else "Hex bytes, e.g. 01 A0 FF") },
                    isError = text.isNotEmpty() && bytes == null,
                    singleLine = true
                )
                TextButton(onClick = { asText = !asText }) {
                    Text(if (asText) "Switch to hex input" else "Switch to text input")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { bytes?.let(onWrite) }, enabled = bytes != null) { Text("Write") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun getPropertiesString(properties: Int): String {
    val props = mutableListOf<String>()
    if (properties and BluetoothGattCharacteristic.PROPERTY_READ != 0) props.add("Read")
    if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) props.add("Write")
    if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) props.add("Write w/o response")
    if (properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) props.add("Notify")
    if (properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) props.add("Indicate")
    return if (props.isEmpty()) "None" else props.joinToString(", ")
}
