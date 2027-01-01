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
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.key
import androidx.compose.material3.Surface
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import android.content.Intent
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.data.NfcStatus
import com.stpaulmesh.bluepulse.domain.FindTarget
import com.stpaulmesh.bluepulse.domain.FixAction
import com.stpaulmesh.bluepulse.domain.FoundTagLinks
import com.stpaulmesh.bluepulse.domain.MakerApp
import com.stpaulmesh.bluepulse.domain.TrackerType

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("scan", "Scan", Icons.Filled.Search),
    // "Interference" doesn't fit under the icon with five tabs on a phone.
    Tab("interference", "Noise", InterferenceIcon),
    Tab("trackers", "Trackers", Icons.Filled.Warning),
    Tab("tools", "Tools", Icons.Filled.Build),
    Tab("settings", "Settings", Icons.Filled.Settings)
)

/** Things only the activity can do: open system settings and the browser, ask for Location. */
data class SystemActions(
    val openWifiSettings: () -> Unit = {},
    val openUrl: (String) -> Unit = {},
    val requestWifiAccess: () -> Unit = {},
    val openLocationSettings: () -> Unit = {},
    /** Reads NFC tags in the app while the found-tag screen is open. */
    val startNfcReader: () -> Unit = {},
    val stopNfcReader: () -> Unit = {},
    val openNfcSettings: () -> Unit = {}
)

/** Simple screen switcher: five tabs, plus device, finder, GATT, terminal, tool and interference screens on top. */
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
    onOpenBluetoothSettings: () -> Unit,
    system: SystemActions = SystemActions()
) {
    var route by rememberSaveable { mutableStateOf("scan") }
    /** Where the device manager returns to (it opens from Scan, Settings and Tools). */
    var managerBack by rememberSaveable { mutableStateOf("tools") }
    /** Where a device page returns to: the Scan or Trackers tab, or the device manager. */
    var deviceBack by rememberSaveable { mutableStateOf("scan") }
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

    val widthDp = LocalConfiguration.current.screenWidthDp
    val rail = widthDp >= RAIL_DP
    val bottomBar: @Composable () -> Unit = {
        if (!rail) NavigationBar {
            tabs.forEach { tab ->
                NavigationBarItem(
                    selected = route == tab.route,
                    onClick = { route = tab.route },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(tab.label) }
                )
            }
        }
    }
    val startScan = { withBluetooth { viewModel.startScanning() } }

    val openScreenRequest by viewModel.openScreenRequest.collectAsStateWithLifecycle()
    LaunchedEffect(openScreenRequest) {
        openScreenRequest?.let {
            if (it in MORE_TOOL_ROUTES) route = it
            viewModel.consumeOpenScreen()
        }
    }

    /** Draws the screen for one route. Two of them can be up at once on a tablet. */
    val screen: @Composable (String) -> Unit = { at ->
        when {
            at in MORE_TOOL_ROUTES -> MoreToolsRoute(at, viewModel, withBluetooth) { route = "tools" }

            at.startsWith("device:") -> {
                val address = at.removePrefix("device:")
                BackHandler { route = deviceBack }
                DeviceDetailScreen(
                    address = address,
                    device = state.devices.firstOrNull { it.address == address },
                    rssiHistory = viewModel.rssiHistory(address),
                    bondState = viewModel.bondState(address),
                    onBack = { route = deviceBack },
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
                    onConnectionHistory = { historyBack = "device:$address"; route = "history:$address" },
                    onMeshNodes = {
                        withBluetooth {
                            viewModel.readMeshNodes(address)
                            route = "mesh:$address"
                        }
                    }
                )
            }

            at.startsWith("mesh:") -> {
                val address = at.removePrefix("mesh:")
                val mesh by viewModel.mesh.collectAsStateWithLifecycle()
                val leave = {
                    viewModel.stopMeshRead()
                    route = "device:$address"
                }
                BackHandler { leave() }
                MeshNodesScreen(
                    title = state.devices.firstOrNull { it.address == address }?.displayName ?: "Meshtastic node",
                    state = mesh?.takeIf { it.address == address } ?: MeshState(address),
                    onRead = { withBluetooth { viewModel.readMeshNodes(address) } },
                    onBack = leave
                )
            }

            at.startsWith("finder:") -> {
                val address = at.removePrefix("finder:")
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
                    onOpenTileApp = tileApp,
                    tileKeySaved = viewModel.tileAccount.collectAsStateWithLifecycle().value.signedIn,
                    help = FinderHelp(viewModel.finderHelpSeen.collectAsStateWithLifecycle().value, viewModel::setFinderHelpSeen)
                )
            }

            at.startsWith("gatt:") -> {
                val address = at.removePrefix("gatt:")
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

            at.startsWith("uart:") -> {
                val address = at.removePrefix("uart:")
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

            at.startsWith("wififinder:") -> {
                val bssid = at.removePrefix("wififinder:")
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
                    stopTone = viewModel::stopTone,
                    help = FinderHelp(viewModel.finderHelpSeen.collectAsStateWithLifecycle().value, viewModel::setFinderHelpSeen)
                )
            }

            at == "meter" -> {
                BackHandler { route = "interference" }
                ReceptionMeterScreen(
                    history = viewModel::receptionHistory,
                    isScanning = state.isScanning,
                    onStartScanning = startScan,
                    onBack = { route = "interference" }
                )
            }

            at == "fixtest" -> {
                val report by viewModel.interference.collectAsStateWithLifecycle()
                val test by viewModel.fixTest.collectAsStateWithLifecycle()
                val run by viewModel.fixRun.collectAsStateWithLifecycle()
                // The same Wi-Fi scanning runs during both measurements, so it can't tip the result.
                DisposableEffect(Unit) {
                    viewModel.acquireWifi(fast = false)
                    onDispose { viewModel.releaseWifi(fast = false) }
                }
                val back = {
                    viewModel.cancelFixRun()
                    route = "interference"
                }
                BackHandler { back() }
                FixTestScreen(
                    test = test,
                    run = run,
                    report = report,
                    isScanning = state.isScanning,
                    onStartScanning = startScan,
                    onMeasure = viewModel::measureFix,
                    onCancel = viewModel::cancelFixRun,
                    onNextFix = viewModel::nextFix,
                    onStartOver = viewModel::clearFixTest,
                    onBack = back
                )
            }

            at == "noisehistory" -> {
                val hours by viewModel.noiseHours.collectAsStateWithLifecycle()
                BackHandler { route = "interference" }
                NoiseHistoryScreen(
                    hours = hours,
                    isScanning = state.isScanning,
                    onStartScanning = startScan,
                    onClear = viewModel::clearNoiseHistory,
                    onBack = { route = "interference" }
                )
            }

            at == "interference" -> {
                val noiseHours by viewModel.noiseHours.collectAsStateWithLifecycle()
                val fixTest by viewModel.fixTest.collectAsStateWithLifecycle()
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
                    fixTestStarted = fixTest.before != null,
                    onFixTest = { route = "fixtest" },
                    noiseHours = noiseHours,
                    onNoiseHistory = { route = "noisehistory" },
                    bottomBar = bottomBar
                )
            }

            at == "devices" -> {
                val paired by viewModel.pairedDevices.collectAsStateWithLifecycle()
                val rules by viewModel.audioRules.collectAsStateWithLifecycle()
                BackHandler { route = managerBack }
                DeviceManagerScreen(
                    devices = paired,
                    audioRules = rules,
                    onRefresh = viewModel::refreshPaired,
                    onBack = { route = managerBack },
                    onOpen = { deviceBack = "devices"; route = "device:$it" },
                    onFindLastPlace = { historyBack = "devices"; route = "history:$it" },
                    onConnectAudio = { a, c -> withBluetooth { viewModel.setAudioConnected(a, c) } },
                    onUnpair = { withBluetooth { viewModel.unpair(it) } },
                    onSetRule = viewModel::setAudioRule,
                    currentVolume = viewModel::currentMediaVolumePercent,
                    onOpenBluetoothSettings = onOpenBluetoothSettings
                )
            }

            at == "history" || at.startsWith("history:") -> {
                val only = at.removePrefix("history").removePrefix(":").ifEmpty { null }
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

            at == "adapter" -> {
                BackHandler { route = "tools" }
                AdapterInfoScreen(
                    readFacts = viewModel::adapterFacts,
                    onBack = { route = "tools" },
                    onShare = { onShareText("Bluetooth chip info", it) },
                    onOpenBluetoothSettings = onOpenBluetoothSettings
                )
            }

            at == "hid" -> {
                val status by viewModel.hid.status.collectAsStateWithLifecycle()
                val paired by viewModel.pairedDevices.collectAsStateWithLifecycle()
                val layout by viewModel.hidLayout.collectAsStateWithLifecycle()
                BackHandler { route = "tools" }
                HidRemoteScreen(
                    status = status,
                    controller = viewModel.hid,
                    pairedDevices = paired,
                    layout = layout,
                    onLayoutChange = viewModel::setHidLayout,
                    onMakeDiscoverable = onMakeDiscoverable,
                    onBack = { route = "tools" }
                )
            }

            at == "spp" -> {
                val paired by viewModel.pairedDevices.collectAsStateWithLifecycle()
                BackHandler { route = "tools" }
                ClassicDevicePicker(
                    devices = paired,
                    onPick = { route = "spp:$it" },
                    onBack = { route = "tools" },
                    onOpenBluetoothSettings = onOpenBluetoothSettings
                )
            }

            at.startsWith("spp:") -> {
                val address = at.removePrefix("spp:")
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

            at == "tools" -> ToolsScreen(
                onOpenDeviceManager = { openManager("tools") },
                onOpenBeacon = { route = "beacon" },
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
                bottomBar = bottomBar,
                extraTools = moreToolEntries { route = it }
            )

            at == "found" -> {
                val tags by viewModel.foundTags.collectAsStateWithLifecycle()
                var nfc by remember { mutableStateOf(viewModel.nfcStatus()) }
                DisposableEffect(Unit) {
                    system.startNfcReader()
                    onDispose { system.stopNfcReader() }
                }
                // NFC may be switched on in Settings and back: check again now and then.
                LaunchedEffect(Unit) {
                    while (true) {
                        kotlinx.coroutines.delay(2_000)
                        val now = viewModel.nfcStatus()
                        if (now != nfc) {
                            nfc = now
                            system.stopNfcReader()
                            system.startNfcReader()
                        }
                    }
                }
                BackHandler { route = "trackers" }
                FoundTagScreen(
                    tags = tags,
                    nfc = nfc,
                    onBack = { route = "trackers" },
                    onOpenPage = { url -> if (FoundTagLinks.isWebLink(url)) system.openUrl(url) },
                    onOpenMap = onOpenMap,
                    onSetNote = viewModel::setFoundTagNote,
                    onDelete = viewModel::removeFoundTag,
                    onOpenNfcSettings = system.openNfcSettings
                )
            }

            at.startsWith("report:") -> {
                val address = at.removePrefix("report:")
                val history by viewModel.trackerHistory.collectAsStateWithLifecycle()
                val tags by viewModel.foundTags.collectAsStateWithLifecycle()
                val safePlaces by viewModel.safePlaces.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                BackHandler { route = "trackers" }
                TrackerReportScreen(
                    address = address,
                    history = history.filter { favorites[it.address]?.owned != true },
                    foundTags = tags,
                    hasSafePlaces = safePlaces.isNotEmpty(),
                    makeReport = viewModel::trackerReport,
                    onSave = viewModel::saveTrackerReport,
                    onShare = { choice, recorded ->
                        scope.launch {
                            val file = viewModel.trackerReportFile(choice, recorded)
                            if (file == null) {
                                onMessage("Couldn't write the report.")
                                return@launch
                            }
                            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                            val send = Intent(Intent.ACTION_SEND)
                                .setType("application/pdf")
                                .putExtra(Intent.EXTRA_STREAM, uri)
                                .putExtra(Intent.EXTRA_SUBJECT, "Bluetooth tracker report")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            context.startActivity(Intent.createChooser(send, "Share tracker report"))
                        }
                    },
                    onNoPicker = { onMessage("This phone has no file picker.") },
                    onBack = { route = "trackers" }
                )
            }

            at == "trackers" -> {
                val history by viewModel.trackerHistory.collectAsStateWithLifecycle()
                val keyFinders by viewModel.keyFindersConnected.collectAsStateWithLifecycle()
                val tileAccount by viewModel.tileAccount.collectAsStateWithLifecycle()
                // Looked up when the tab opens, so an app installed meanwhile shows up next time.
                val makerApps = remember { mutableMapOf<TrackerType, List<MakerApp>>() }
                val hasNfc = remember { viewModel.nfcStatus() != NfcStatus.NONE }
                TrackersScreen(
                    liveTrackers = state.devices.filter { it.trackerType.isTracker },
                    history = history,
                    isScanning = state.isScanning,
                    onStartScanning = startScan,
                    onOpenDevice = { deviceBack = "trackers"; route = "device:$it" },
                    onFind = { finderBack = "trackers"; route = "finder:$it" },
                    onRing = { withBluetooth { viewModel.playTrackerSound(it) } },
                    onOpenMap = onOpenMap,
                    onClearHistory = viewModel::clearTrackerHistory,
                    bottomBar = bottomBar,
                    favorites = favorites,
                    connectedToPhone = viewModel::isConnectedToPhone,
                    onClaim = viewModel::claimTracker,
                    onUnclaim = viewModel::unclaimTracker,
                    makerApps = { type -> makerApps.getOrPut(type) { viewModel.installedMakerApps(type) } },
                    onOpenMakerApp = { app -> if (!viewModel.openMakerApp(app)) onMessage("Couldn't open the app.") },
                    keyFindersConnected = keyFinders,
                    onWatchChange = { address, on -> withBluetooth { viewModel.setKeyFinderWatch(address, on) } },
                    onOpenFoundTags = if (hasNfc) ({ route = "found" }) else null,
                    canRingTiles = tileAccount.signedIn,
                    onReport = { route = "report:$it" }
                )
            }

            // Beacon lives in Tools: six tabs don't fit on a phone.
            at == "beacon" -> {
                val status by viewModel.beaconStatus.collectAsStateWithLifecycle()
                BackHandler { route = "tools" }
                BeaconScreen(
                    status = status,
                    phoneName = viewModel.phoneBluetoothName(),
                    onStart = { config -> withBluetooth { viewModel.startBeacon(config) } },
                    onError = viewModel::beaconError,
                    onStop = viewModel::stopBeacon,
                    bottomBar = {},
                    onBack = { route = "tools" }
                )
            }

            at == "settings" -> {
                val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
                val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
                val alertFav by viewModel.alertFavorites.collectAsStateWithLifecycle()
                val alertNew by viewModel.alertNewDevices.collectAsStateWithLifecycle()
                val alertLeft by viewModel.alertLeftBehind.collectAsStateWithLifecycle()
                val safePlaces by viewModel.safePlaces.collectAsStateWithLifecycle()
                val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
                val pendingRestore by viewModel.pendingRestore.collectAsStateWithLifecycle()
                val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
                    it?.let(viewModel::saveBackup)
                }
                val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
                    it?.let(viewModel::openBackup)
                }
                val noPicker = "This phone has no file picker."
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
                    safePlaces = safePlaces,
                    onAddSafePlace = viewModel::addSafePlaceHere,
                    onRemoveSafePlace = viewModel::removeSafePlace,
                    tileAccount = if (viewModel.tileAccess != null) {
                        {
                            val tile by viewModel.tileAccount.collectAsStateWithLifecycle()
                            TileAccountCard(state = tile, onSignIn = viewModel::signInToTile, onSignOut = viewModel::signOutOfTile)
                        }
                    } else null,
                    backup = {
                        BackupCard(
                            busy = backupBusy,
                            pending = pendingRestore,
                            onSave = {
                                val name = "BluePulse-backup-${java.time.LocalDate.now()}.json"
                                runCatching { saveBackup.launch(name) }.onFailure { onMessage(noPicker) }
                            },
                            // Any type: file apps disagree on what kind of file a .json is.
                            onOpen = { runCatching { openBackup.launch(arrayOf("*/*")) }.onFailure { onMessage(noPicker) } },
                            onRestore = viewModel::confirmRestore,
                            onCancel = viewModel::cancelRestore
                        )
                    },
                    updates = if (viewModel.updater != null) {
                        {
                            val mode by viewModel.updateMode.collectAsStateWithLifecycle()
                            val checkOnStartup by viewModel.updateCheckOnStartup.collectAsStateWithLifecycle()
                            val interval by viewModel.updateInterval.collectAsStateWithLifecycle()
                            val updateState by viewModel.updateState.collectAsStateWithLifecycle()
                            UpdatesCard(
                                mode = mode,
                                checkOnStartup = checkOnStartup,
                                interval = interval,
                                state = updateState,
                                onSelectMode = viewModel::setUpdateMode,
                                onCheckOnStartup = viewModel::setUpdateCheckOnStartup,
                                onSelectInterval = viewModel::setUpdateInterval,
                                onCheck = { viewModel.checkForUpdates(interactive = true) },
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
                onOpenDevice = { deviceBack = "scan"; route = "device:$it" },
                onOpenPaired = { openManager("scan") },
                onExport = onExportCsv,
                bottomBar = bottomBar,
                onOpenInterference = { route = "interference" },
                selected = route.removePrefix("device:").takeIf { it != route }
            )
        }
    }

    // A tab keeps its filters and its place in the list while another screen is up.
    val saved = rememberSaveableStateHolder()
    val tab: @Composable (String) -> Unit = { at -> saved.SaveableStateProvider(at) { screen(at) } }
    val open = route.takeIf { it.startsWith("device:") && deviceBack in LIST_TABS }
    val list = if (open != null) deviceBack else route.takeIf { it in LIST_TABS }

    // The screens in the middle don't reach the sides, so something has to color those.
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(Modifier.fillMaxSize()) {
            val twoPanes = widthDp >= TWO_PANE_DP && list != null
            val showRail = rail && (twoPanes || tabs.any { it.route == route })
            if (showRail) {
                NavigationRail {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        tabs.forEach { t ->
                            NavigationRailItem(
                                selected = t.route == (if (twoPanes) list else route),
                                onClick = { route = t.route },
                                icon = { Icon(t.icon, contentDescription = null) },
                                label = { Text(t.label) }
                            )
                        }
                    }
                }
            }
            Box(
                Modifier.weight(1f).then(
                    if (showRail) Modifier.consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.Start)) else Modifier
                )
            ) {
                when {
                    twoPanes -> TwoPanes(
                        list = { tab(list!!) },
                        detail = open?.let { { key(it) { screen(it) } } }
                    )
                    else -> OnePane { if (tabs.any { it.route == route }) tab(route) else key(route) { screen(route) } }
                }
            }
        }
    }
}

/** The tabs with a list of devices, which share a wide screen with the device you pick. */
private val LIST_TABS = setOf("scan", "trackers")
