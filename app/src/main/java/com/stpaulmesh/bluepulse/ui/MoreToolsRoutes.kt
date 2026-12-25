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
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Screens reached from the Tools tab that were added after the first set (earbuds, battery…). */
internal val MORE_TOOL_ROUTES = setOf("earbuds", "battery")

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
    }
}
