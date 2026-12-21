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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("scan", "Scan", Icons.Filled.Search),
    Tab("trackers", "Trackers", Icons.Filled.Warning),
    Tab("beacon", "Beacon", Icons.AutoMirrored.Filled.Send),
    Tab("tools", "Tools", Icons.Filled.Build),
    Tab("settings", "Settings", Icons.Filled.Settings)
)

/** Simple screen switcher: five tabs, plus device, finder, GATT, terminal and tool screens on top. */
@Composable
fun BluePulseRoot(
    viewModel: MainViewModel,
    withBluetooth: (() -> Unit) -> Unit,
    onExportCsv: () -> Unit,
    onOpenMap: (Double, Double, String) -> Unit,
    onMessage: (String) -> Unit,
    onShareText: (String, String) -> Unit,
    onSendFile: () -> Unit,
    onShareApp: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onOpenBluetoothSettings: () -> Unit
) {
    var route by rememberSaveable { mutableStateOf("scan") }
    /** Where the device manager returns to (it opens from Scan, Settings and Tools). */
    var managerBack by rememberSaveable { mutableStateOf("tools") }
    var historyBack by rememberSaveable { mutableStateOf("tools") }
    /** Where the finder returns to: the device page, or the Trackers tab. */
    var finderBack by rememberSaveable { mutableStateOf<String?>(null) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val linkState by viewModel.linkState.collectAsStateWithLifecycle()
    val tileApp: (() -> Unit)? = if (remember { viewModel.hasTileApp() }) {
        { if (!viewModel.openTileApp()) onMessage("Couldn't open the Tile app.") }
    } else null
    val macros by viewModel.macros.collectAsStateWithLifecycle()
    val toolMessage by viewModel.toolMessage.collectAsStateWithLifecycle()

    LaunchedEffect(toolMessage) {
        toolMessage?.let {
            onMessage(it)
            viewModel.consumeToolMessage()
        }
    }
    val openManager = { from: String ->
        withBluetooth {
            managerBack = from
            viewModel.openDeviceManager()
            route = "devices"
        }
    }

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
                onFind = { finderBack = "device:$address"; route = "finder:$address" },
                onInspectGatt = {
                    withBluetooth {
                        viewModel.connectGatt(address)
                        route = "gatt:$address"
                    }
                },
                onPlaySound = { withBluetooth { viewModel.playTrackerSound(address) } },
                onConnectionHistory = { historyBack = "device:$address"; route = "history:$address" }
            )
        }

        route.startsWith("finder:") -> {
            val address = route.removePrefix("finder:")
            val device = state.devices.firstOrNull { it.address == address }
            val leave = { route = finderBack ?: "device:$address" }
            BackHandler { leave() }
            FinderScreen(
                address = address,
                device = device,
                favorite = favorites[address],
                isScanning = state.isScanning,
                onStartScanning = startScan,
                onBack = leave,
                playTone = viewModel::playTone,
                stopTone = viewModel::stopTone,
                onOpenMap = onOpenMap,
                devices = state.devices,
                onRing = if (device?.trackerType?.isTracker == true || favorites[address]?.owned == true) {
                    { withBluetooth { viewModel.playTrackerSound(address) } }
                } else null,
                onFollowNewAddress = { next ->
                    if (finderBack?.startsWith("device:") == true) finderBack = "device:$next"
                    route = "finder:$next"
                },
                linkState = linkState,
                isConnectedToPhone = { viewModel.isConnectedToPhone(address) },
                onStartLink = { withBluetooth { viewModel.startLink(address) } },
                onStopLink = viewModel::stopLink,
                onOpenTileApp = tileApp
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
                macros = macros,
                onEditMacro = viewModel::setMacro,
                onShareLog = { onShareText("Blue Pulse terminal log", it) },
                onBack = { route = "gatt:$address" }
            )
        }

        route == "devices" -> {
            val paired by viewModel.pairedDevices.collectAsStateWithLifecycle()
            val rules by viewModel.audioRules.collectAsStateWithLifecycle()
            BackHandler { route = managerBack }
            DeviceManagerScreen(
                devices = paired,
                audioRules = rules,
                onRefresh = viewModel::refreshPaired,
                onBack = { route = managerBack },
                onOpen = { route = "device:$it" },
                onFindLastPlace = { historyBack = "devices"; route = "history:$it" },
                onConnectAudio = { a, c -> withBluetooth { viewModel.setAudioConnected(a, c) } },
                onUnpair = { withBluetooth { viewModel.unpair(it) } },
                onSetRule = viewModel::setAudioRule,
                currentVolume = viewModel::currentMediaVolumePercent,
                onOpenBluetoothSettings = onOpenBluetoothSettings
            )
        }

        route == "history" || route.startsWith("history:") -> {
            val only = route.removePrefix("history").removePrefix(":").ifEmpty { null }
            val events by viewModel.connectionEvents.collectAsStateWithLifecycle()
            val back = { route = historyBack }
            BackHandler { back() }
            ConnectionHistoryScreen(
                events = events,
                onlyAddress = only,
                onBack = back,
                onOpenMap = onOpenMap,
                onClear = viewModel::clearConnectionHistory
            )
        }

        route == "adapter" -> {
            BackHandler { route = "tools" }
            AdapterInfoScreen(
                readFacts = viewModel::adapterFacts,
                onBack = { route = "tools" },
                onShare = { onShareText("Bluetooth chip info", it) },
                onOpenBluetoothSettings = onOpenBluetoothSettings
            )
        }

        route == "hid" -> {
            val status by viewModel.hid.status.collectAsStateWithLifecycle()
            val paired by viewModel.pairedDevices.collectAsStateWithLifecycle()
            BackHandler { route = "tools" }
            HidRemoteScreen(
                status = status,
                controller = viewModel.hid,
                pairedDevices = paired,
                onMakeDiscoverable = onMakeDiscoverable,
                onBack = { route = "tools" }
            )
        }

        route == "spp" -> {
            val paired by viewModel.pairedDevices.collectAsStateWithLifecycle()
            BackHandler { route = "tools" }
            ClassicDevicePicker(
                devices = paired,
                onPick = { route = "spp:$it" },
                onBack = { route = "tools" },
                onOpenBluetoothSettings = onOpenBluetoothSettings
            )
        }

        route.startsWith("spp:") -> {
            val address = route.removePrefix("spp:")
            val paired by viewModel.pairedDevices.collectAsStateWithLifecycle()
            val leave = {
                viewModel.classicSerial.disconnect()
                route = "spp"
            }
            BackHandler { leave() }
            ClassicTerminalScreen(
                repo = viewModel.classicSerial,
                address = address,
                name = paired.firstOrNull { it.address == address }?.name ?: address,
                macros = macros,
                onEditMacro = viewModel::setMacro,
                onShareLog = { onShareText("Blue Pulse serial log", it) },
                onBack = leave
            )
        }

        route == "tools" -> ToolsScreen(
            onOpenDeviceManager = { openManager("tools") },
            onOpenConnectionHistory = { historyBack = "tools"; route = "history" },
            onOpenHidRemote = {
                withBluetooth {
                    viewModel.openDeviceManager()
                    route = "hid"
                }
            },
            onOpenClassicTerminal = {
                withBluetooth {
                    viewModel.openDeviceManager()
                    route = "spp"
                }
            },
            onOpenAdapterInfo = { withBluetooth { route = "adapter" } },
            onSendFile = onSendFile,
            onShareApp = onShareApp,
            onMakeDiscoverable = { withBluetooth { onMakeDiscoverable() } },
            bottomBar = bottomBar
        )

        route == "trackers" -> {
            val history by viewModel.trackerHistory.collectAsStateWithLifecycle()
            TrackersScreen(
                liveTrackers = state.devices.filter { it.trackerType.isTracker },
                history = history,
                isScanning = state.isScanning,
                onStartScanning = startScan,
                onOpenDevice = { route = "device:$it" },
                onFind = { finderBack = "trackers"; route = "finder:$it" },
                onRing = { withBluetooth { viewModel.playTrackerSound(it) } },
                onOpenMap = onOpenMap,
                onClearHistory = viewModel::clearTrackerHistory,
                bottomBar = bottomBar,
                favorites = favorites,
                connectedToPhone = viewModel::isConnectedToPhone,
                onClaim = viewModel::claimTracker,
                onUnclaim = viewModel::unclaimTracker,
                onOpenTileApp = tileApp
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
            val alertLeft by viewModel.alertLeftBehind.collectAsStateWithLifecycle()
            SettingsScreen(
                themeMode = themeMode,
                dynamicColor = dynamicColor,
                autoReconnect = state.autoReconnectEnabled,
                alertFavorites = alertFav,
                alertNewDevices = alertNew,
                alertLeftBehind = alertLeft,
                onThemeMode = viewModel::setThemeMode,
                onDynamicColor = viewModel::setDynamicColor,
                onAutoReconnect = viewModel::toggleAutoReconnect,
                onAlertFavorites = viewModel::setAlertFavorites,
                onAlertNewDevices = viewModel::setAlertNewDevices,
                onAlertLeftBehind = viewModel::setAlertLeftBehind,
                onOpenPaired = { openManager("settings") },
                updates = if (viewModel.updater != null) {
                    {
                        val enabled by viewModel.updatesEnabled.collectAsStateWithLifecycle()
                        val updateState by viewModel.updateState.collectAsStateWithLifecycle()
                        UpdatesCard(
                            enabled = enabled,
                            state = updateState,
                            onEnabled = viewModel::setUpdatesEnabled,
                            onCheck = { viewModel.checkForUpdates() },
                            onDownload = viewModel::downloadUpdate,
                            onInstall = { viewModel.installUpdate() }
                        )
                    }
                } else null,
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
            onOpenPaired = { openManager("scan") },
            onExport = onExportCsv,
            bottomBar = bottomBar
        )
    }
}
