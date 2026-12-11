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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.stpaulmesh.bluepulse.decoder.hexToBytesOrNull
import com.stpaulmesh.bluepulse.ui.theme.MonoStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GattInspectorScreen(
    deviceAddress: String,
    deviceName: String?,
    connectionState: GattConnectionState,
    services: List<BluetoothGattService>,
    values: Map<String, String>,
    message: String?,
    onBackClick: () -> Unit,
    onReconnect: () -> Unit,
    onReadCharacteristic: (BluetoothGattCharacteristic) -> Unit,
    onWriteCharacteristic: (BluetoothGattCharacteristic, ByteArray) -> Unit
) {
    var writeTarget by remember { mutableStateOf<BluetoothGattCharacteristic?>(null) }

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
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Link: ${connectionState.label}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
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

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Discovered GATT Services (${services.size})",
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(services, key = { "${it.uuid}-${it.instanceId}" }) { service ->
                    GattServiceCard(
                        service = service,
                        values = values,
                        onReadCharacteristic = onReadCharacteristic,
                        onWriteClick = { writeTarget = it }
                    )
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
    values: Map<String, String>,
    onReadCharacteristic: (BluetoothGattCharacteristic) -> Unit,
    onWriteClick: (BluetoothGattCharacteristic) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Service: ${service.uuid}",
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = (if (service.type == BluetoothGattService.SERVICE_TYPE_PRIMARY) "Primary Service" else "Secondary Service") +
                    " • ${service.characteristics.size} characteristic(s) • tap to ${if (expanded) "collapse" else "expand"}",
                style = MaterialTheme.typography.bodySmall
            )

            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Characteristics:",
                    style = MaterialTheme.typography.titleSmall
                )

                service.characteristics.forEach { characteristic ->
                    val props = characteristic.properties
                    val canRead = props and BluetoothGattCharacteristic.PROPERTY_READ != 0
                    val canWrite = props and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                        BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        Text(
                            text = "UUID: ${characteristic.uuid}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Properties: ${getPropertiesString(props)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        values["${service.uuid}/${characteristic.uuid}"]?.let { v ->
                            SelectionContainer { Text("Value: $v", style = MonoStyle) }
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
                Text(characteristic.uuid.toString(), style = MaterialTheme.typography.bodySmall)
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
