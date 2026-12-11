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

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("scan", "Scan", Icons.Filled.Search),
    Tab("beacon", "Beacon", Icons.AutoMirrored.Filled.Send),
    Tab("settings", "Settings", Icons.Filled.Settings)
)

/** Simple screen switcher: three tabs, plus device-detail and GATT screens pushed on top. */
@Composable
fun BluePulseRoot(
    viewModel: MainViewModel,
    withBluetooth: (() -> Unit) -> Unit,
    onExportCsv: () -> Unit
) {
    var route by rememberSaveable { mutableStateOf("scan") }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val bottomBar: @Composable () -> Unit = {
        NavigationBar {
            tabs.forEach { tab ->
                NavigationBarItem(
                    selected = route == tab.route,
                    onClick = { route = tab.route },
                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                    label = { Text(tab.label) }
                )
            }
        }
    }

    when {
        route.startsWith("device:") -> {
            val address = route.removePrefix("device:")
            BackHandler { route = "scan" }
            DeviceDetailScreen(
                address = address,
                device = state.devices.firstOrNull { it.address == address },
                onBack = { route = "scan" },
                onTrustedChange = { viewModel.setTrusted(address, it) },
                onInspectGatt = {
                    withBluetooth {
                        viewModel.connectGatt(address)
                        route = "gatt:$address"
                    }
                },
                playTone = viewModel::playTone,
                stopTone = viewModel::stopTone
            )
        }

        route.startsWith("gatt:") -> {
            val address = route.removePrefix("gatt:")
            val services by viewModel.gatt.gattServices.collectAsStateWithLifecycle()
            val connection by viewModel.gatt.connectionState.collectAsStateWithLifecycle()
            val values by viewModel.gatt.values.collectAsStateWithLifecycle()
            val message by viewModel.gatt.message.collectAsStateWithLifecycle()
            val leave = {
                viewModel.disconnectGatt()
                route = "device:$address"
            }
            BackHandler { leave() }
            GattInspectorScreen(
                deviceAddress = address,
                deviceName = state.devices.firstOrNull { it.address == address }?.name,
                connectionState = connection,
                services = services,
                values = values,
                message = message,
                onBackClick = leave,
                onReconnect = { withBluetooth { viewModel.connectGatt(address) } },
                onReadCharacteristic = viewModel::readCharacteristic,
                onWriteCharacteristic = viewModel::writeCharacteristic
            )
        }

        route == "beacon" -> {
            val status by viewModel.beaconStatus.collectAsStateWithLifecycle()
            BeaconScreen(
                status = status,
                phoneName = viewModel.phoneBluetoothName(),
                onStart = { uuid -> withBluetooth { viewModel.startBeacon(uuid) } },
                onStop = viewModel::stopBeacon,
                bottomBar = bottomBar
            )
        }

        route == "settings" -> {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
            SettingsScreen(
                themeMode = themeMode,
                dynamicColor = dynamicColor,
                autoReconnect = state.autoReconnectEnabled,
                onThemeMode = viewModel::setThemeMode,
                onDynamicColor = viewModel::setDynamicColor,
                onAutoReconnect = viewModel::toggleAutoReconnect,
                bottomBar = bottomBar
            )
        }

        else -> BluePulseDashboardScreen(
            viewModel = viewModel,
            onStartScanning = { withBluetooth { viewModel.startScanning() } },
            onOpenDevice = { route = "device:$it" },
            onExport = onExportCsv,
            bottomBar = bottomBar
        )
    }
}
