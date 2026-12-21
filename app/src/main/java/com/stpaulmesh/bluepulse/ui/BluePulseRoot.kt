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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.domain.FindTarget
import com.stpaulmesh.bluepulse.domain.FixAction

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("scan", "Scan", Icons.Filled.Search),
    // "Interference" doesn't fit under the icon with five tabs on a phone.
    Tab("interference", "Noise", InterferenceIcon),
    Tab("trackers", "Trackers", Icons.Filled.Warning),
    Tab("beacon", "Beacon", Icons.AutoMirrored.Filled.Send),
    Tab("settings", "Settings", Icons.Filled.Settings)
)

/** Things only the activity can do: open system settings and the browser, ask for Location. */
data class SystemActions(
    val openWifiSettings: () -> Unit = {},
    val openUrl: (String) -> Unit = {},
    val requestWifiAccess: () -> Unit = {},
    val openLocationSettings: () -> Unit = {}
)

/** Simple screen switcher: five tabs, plus device, finder, GATT, terminal, paired and meter screens on top. */
@Composable
fun BluePulseRoot(
    viewModel: MainViewModel,
    withBluetooth: (() -> Unit) -> Unit,
    onExportCsv: () -> Unit,
    onOpenMap: (Double, Double, String) -> Unit,
    onMessage: (String) -> Unit,
    system: SystemActions = SystemActions()
) {
    var route by rememberSaveable { mutableStateOf("scan") }
    // Where Back goes from the finder: the device screen, or the interference list.
    var finderBack by rememberSaveable { mutableStateOf("scan") }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()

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
    val startScan = { withBluetooth { viewModel.startScanning() } }

    when {
        route.startsWith("device:") -> {
            val address = route.removePrefix("device:")
            BackHandler { route = "scan" }
            DeviceDetailScreen(
                address = address,
                device = state.devices.firstOrNull { it.address == address },
                rssiHistory = viewModel.rssiHistory(address),
                bondState = viewModel.bondState(address),
                onBack = { route = "scan" },
                onTrustedChange = { viewModel.setTrusted(address, it) },
                onFavoriteChange = { viewModel.setFavorite(address, it) },
                onRename = { viewModel.rename(address, it) },
                onPair = {
                    withBluetooth {
                        if (!viewModel.pair(address)) onMessage("Android didn't start pairing. Try from Bluetooth settings.")
                    }
                },
                onFind = {
                    finderBack = "device:$address"
                    route = "finder:$address"
                },
                onInspectGatt = {
                    withBluetooth {
                        viewModel.connectGatt(address)
                        route = "gatt:$address"
                    }
                }
            )
        }

        route.startsWith("finder:") -> {
            val address = route.removePrefix("finder:")
            val back = finderBack.takeIf { it == "interference" } ?: "device:$address"
            BackHandler { route = back }
            FinderScreen(
                address = address,
                device = state.devices.firstOrNull { it.address == address },
                favorite = favorites[address],
                isScanning = state.isScanning,
                onStartScanning = startScan,
                onBack = { route = back },
                playTone = viewModel::playTone,
                stopTone = viewModel::stopTone,
                onOpenMap = onOpenMap
            )
        }

        route.startsWith("gatt:") -> {
            val address = route.removePrefix("gatt:")
            val g = viewModel.gatt
            val services by g.gattServices.collectAsStateWithLifecycle()
            val connection by g.connectionState.collectAsStateWithLifecycle()
            val values by g.values.collectAsStateWithLifecycle()
            val notifying by g.notifying.collectAsStateWithLifecycle()
            val summary by g.summary.collectAsStateWithLifecycle()
            val mtu by g.mtu.collectAsStateWithLifecycle()
            val log by g.log.collectAsStateWithLifecycle()
            val uart by g.uartProfile.collectAsStateWithLifecycle()
            val message by g.message.collectAsStateWithLifecycle()
            val leave = {
                viewModel.disconnectGatt()
                route = "device:$address"
            }
            BackHandler { leave() }
            GattInspectorScreen(
                deviceAddress = address,
                deviceName = state.devices.firstOrNull { it.address == address }?.displayName,
                connectionState = connection,
                services = services,
                values = values,
                notifying = notifying,
                summary = summary,
                mtu = mtu,
                log = log,
                uartProfile = uart,
                message = message,
                onBackClick = leave,
                onReconnect = { withBluetooth { viewModel.connectGatt(address) } },
                onOpenUart = { route = "uart:$address" },
                onReadCharacteristic = viewModel::readCharacteristic,
                onWriteCharacteristic = viewModel::writeCharacteristic,
                onNotify = viewModel::setNotify
            )
        }

        route.startsWith("uart:") -> {
            val address = route.removePrefix("uart:")
            BackHandler { route = "gatt:$address" }
            UartTerminalScreen(
                gatt = viewModel.gatt,
                title = state.devices.firstOrNull { it.address == address }?.displayName ?: address,
                onBack = { route = "gatt:$address" }
            )
        }

        route.startsWith("wififinder:") -> {
            val bssid = route.removePrefix("wififinder:")
            val wifi by viewModel.wifiState.collectAsStateWithLifecycle()
            DisposableEffect(Unit) {
                viewModel.acquireWifi(fast = true)
                onDispose { viewModel.releaseWifi(fast = true) }
            }
            BackHandler { route = "interference" }
            WifiFinderScreen(
                bssid = bssid,
                ap = wifi.aps.firstOrNull { it.bssid.equals(bssid, ignoreCase = true) },
                connected = wifi.own?.bssid?.equals(bssid, ignoreCase = true) == true,
                throttled = wifi.throttled,
                onBack = { route = "interference" },
                playTone = viewModel::playTone,
                stopTone = viewModel::stopTone
            )
        }

        route == "meter" -> {
            BackHandler { route = "interference" }
            ReceptionMeterScreen(
                history = viewModel::receptionHistory,
                isScanning = state.isScanning,
                onStartScanning = startScan,
                onBack = { route = "interference" }
            )
        }

        route == "interference" -> {
            val report by viewModel.interference.collectAsStateWithLifecycle()
            val wifi by viewModel.wifiState.collectAsStateWithLifecycle()
            DisposableEffect(Unit) {
                viewModel.acquireWifi(fast = false)
                onDispose { viewModel.releaseWifi(fast = false) }
            }
            InterferenceScreen(
                report = report,
                wifi = wifi,
                isScanning = state.isScanning,
                onStartScanning = startScan,
                onFind = { target ->
                    when (target) {
                        is FindTarget.Bluetooth -> {
                            finderBack = "interference"
                            route = "finder:${target.address}"
                        }
                        is FindTarget.Wifi -> route = "wififinder:${target.bssid}"
                        FindTarget.Reception -> route = "meter"
                    }
                },
                onAction = { action, source ->
                    when (action) {
                        FixAction.OPEN_WIFI_SETTINGS -> system.openWifiSettings()
                        FixAction.OPEN_ROUTER_PAGE -> viewModel.routerUrl()?.let(system.openUrl)
                            ?: onMessage("Couldn't find your router's address. It's usually printed on a label on the router.")
                        FixAction.MARK_TRUSTED -> {
                            (source.find as? FindTarget.Bluetooth)?.let { viewModel.setTrusted(it.address, true) }
                            onMessage("Marked as yours. Blue Pulse will leave it out of the interference list.")
                        }
                    }
                },
                onAllowWifi = system.requestWifiAccess,
                onOpenLocationSettings = system.openLocationSettings,
                bottomBar = bottomBar
            )
        }

        route == "paired" -> {
            BackHandler { route = "settings" }
            PairedDevicesScreen(
                devices = viewModel.pairedDevices(),
                onBack = { route = "settings" },
                onOpen = { route = "device:$it" }
            )
        }

        route == "trackers" -> {
            val history by viewModel.trackerHistory.collectAsStateWithLifecycle()
            TrackersScreen(
                liveTrackers = state.devices.filter { it.trackerType.isTracker },
                history = history,
                isScanning = state.isScanning,
                onStartScanning = startScan,
                onOpenDevice = { route = "device:$it" },
                onOpenMap = onOpenMap,
                onClearHistory = viewModel::clearTrackerHistory,
                bottomBar = bottomBar
            )
        }

        route == "beacon" -> {
            val status by viewModel.beaconStatus.collectAsStateWithLifecycle()
            BeaconScreen(
                status = status,
                phoneName = viewModel.phoneBluetoothName(),
                onStart = { config -> withBluetooth { viewModel.startBeacon(config) } },
                onError = viewModel::beaconError,
                onStop = viewModel::stopBeacon,
                bottomBar = bottomBar
            )
        }

        route == "settings" -> {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
            val alertFav by viewModel.alertFavorites.collectAsStateWithLifecycle()
            val alertNew by viewModel.alertNewDevices.collectAsStateWithLifecycle()
            SettingsScreen(
                themeMode = themeMode,
                dynamicColor = dynamicColor,
                autoReconnect = state.autoReconnectEnabled,
                alertFavorites = alertFav,
                alertNewDevices = alertNew,
                onThemeMode = viewModel::setThemeMode,
                onDynamicColor = viewModel::setDynamicColor,
                onAutoReconnect = viewModel::toggleAutoReconnect,
                onAlertFavorites = viewModel::setAlertFavorites,
                onAlertNewDevices = viewModel::setAlertNewDevices,
                onOpenPaired = { withBluetooth { route = "paired" } },
                bottomBar = bottomBar
            )
        }

        else -> BluePulseDashboardScreen(
            viewModel = viewModel,
            onStartScanning = startScan,
            onClassicScan = {
                withBluetooth {
                    if (!viewModel.startClassicScan()) onMessage("Classic Bluetooth discovery couldn't start.")
                }
            },
            onOpenDevice = { route = "device:$it" },
            onOpenPaired = { withBluetooth { route = "paired" } },
            onExport = onExportCsv,
            bottomBar = bottomBar,
            onOpenInterference = { route = "interference" }
        )
    }
}
