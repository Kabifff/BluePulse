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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Screens reached from the Tools tab that were added after the first set (earbuds, battery…). */
internal val MORE_TOOL_ROUTES = setOf("earbuds", "battery", "autoconnect", "scanlog")

/** Their entries in the Tools list. */
internal fun moreToolEntries(navigate: (String) -> Unit): List<ToolEntry> = listOf(
    ToolEntry(
        Icons.Filled.Person, "Earbuds battery & ear detection",
        "AirPods and Beats: each earbud's and the case's battery, a popup when they connect, pause when you take one out"
    ) { navigate("earbuds") },
    ToolEntry(
        Icons.Filled.CheckCircle, "Battery history",
        "Battery of your headsets, watches and AirPods over time, how fast they drain, and a low-battery alert"
    ) { navigate("battery") },
    ToolEntry(
        Icons.Filled.Refresh, "Auto-connect audio",
        "Connect your headphones, speaker or car in your order of preference, with retries and a Quick Settings tile"
    ) { navigate("autoconnect") },
    ToolEntry(
        Icons.Filled.DateRange, "Scan log",
        "Keep a long-term log of every device heard, with charts per device and JSON export"
    ) { navigate("scanlog") },
)

@Composable
internal fun MoreToolsRoute(
    route: String,
    viewModel: MainViewModel,
    withBluetooth: (() -> Unit) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    when (route) {
        "earbuds" -> {
            val reading by viewModel.earbuds.collectAsStateWithLifecycle()
            val connected by viewModel.earbudsConnected.collectAsStateWithLifecycle()
            val popup by viewModel.earbudsPopup.collectAsStateWithLifecycle()
            val ear by viewModel.earDetection.collectAsStateWithLifecycle()
            EarbudsScreen(
                reading = reading,
                connectedName = connected,
                popupOn = popup,
                earDetectionOn = ear,
                onPopupChange = viewModel::setEarbudsPopup,
                onEarDetectionChange = viewModel::setEarDetection,
                onStartLooking = { withBluetooth { viewModel.startEarbudsScan() } },
                onStopLooking = viewModel::stopEarbudsScan,
                onBack = onBack
            )
        }
        "battery" -> {
            val summaries by viewModel.batterySummaries.collectAsStateWithLifecycle()
            val readings by viewModel.batteryReadings.collectAsStateWithLifecycle()
            val alertOn by viewModel.lowBatteryAlert.collectAsStateWithLifecycle()
            val alertPct by viewModel.lowBatteryPercent.collectAsStateWithLifecycle()
            BatteryScreen(
                summaries = summaries,
                readings = readings,
                alertOn = alertOn,
                alertPercent = alertPct,
                onAlertChange = viewModel::setLowBatteryAlert,
                onAlertPercentChange = viewModel::setLowBatteryPercent,
                onRefresh = { withBluetooth { viewModel.refreshBatteries() } },
                onForget = viewModel::forgetBattery,
                onClear = viewModel::clearBatteryHistory,
                onBack = onBack
            )
        }
        "autoconnect" -> {
            val paired by viewModel.pairedDevices.collectAsStateWithLifecycle()
            val order by viewModel.autoConnectOrder.collectAsStateWithLifecycle()
            val wait by viewModel.autoConnectWaitSec.collectAsStateWithLifecycle()
            val rounds by viewModel.autoConnectRounds.collectAsStateWithLifecycle()
            val higher by viewModel.autoConnectPreferHigher.collectAsStateWithLifecycle()
            val btOn by viewModel.autoConnectOnBluetoothOn.collectAsStateWithLifecycle()
            val status by viewModel.autoConnectStatus.collectAsStateWithLifecycle()
            val running by viewModel.autoConnectRunning.collectAsStateWithLifecycle()
            AutoConnectScreen(
                paired = paired, order = order, waitSec = wait, rounds = rounds, preferHigher = higher,
                onBluetoothOn = btOn, status = status, running = running,
                onOrderChange = viewModel::setAutoConnectOrder,
                onWaitChange = viewModel::setAutoConnectWaitSec,
                onRoundsChange = viewModel::setAutoConnectRounds,
                onPreferHigherChange = viewModel::setAutoConnectPreferHigher,
                onBluetoothOnChange = viewModel::setAutoConnectOnBluetoothOn,
                onRun = { withBluetooth { viewModel.runAutoConnect() } },
                onCancel = viewModel::cancelAutoConnect,
                onLoadDevices = { withBluetooth { viewModel.openDeviceManager() } },
                onBack = onBack
            )
        }
        "scanlog" -> {
            val enabled by viewModel.scanLogEnabled.collectAsStateWithLifecycle()
            val days by viewModel.scanLogDays.collectAsStateWithLifecycle()
            val devices by viewModel.scanLogDevices.collectAsStateWithLifecycle()
            val bytes by viewModel.scanLogBytes.collectAsStateWithLifecycle()
            val loading by viewModel.scanLogLoading.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            ScanLogScreen(
                enabled = enabled, days = days, devices = devices, sizeBytes = bytes, loading = loading,
                onEnabledChange = viewModel::setScanLogEnabled,
                onDaysChange = viewModel::setScanLogDays,
                onRefresh = viewModel::refreshScanLog,
                loadEntries = viewModel::scanLogEntries,
                onExport = { address ->
                    scope.launch {
                        val file = viewModel.exportScanLog(address)
                        if (file == null) {
                            Toast.makeText(context, "Couldn't write the export.", Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("application/json")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .putExtra(Intent.EXTRA_SUBJECT, file.name)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, "Export scan log"))
                    }
                },
                onClear = viewModel::clearScanLog,
                onBack = onBack
            )
        }
    }
}
