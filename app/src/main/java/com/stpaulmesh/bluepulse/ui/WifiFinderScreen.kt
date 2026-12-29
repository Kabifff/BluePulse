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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.WifiScanner
import com.stpaulmesh.bluepulse.domain.WifiAp
import com.stpaulmesh.bluepulse.domain.WifiBand

/** Finds a Wi-Fi router or access point the same way: direction sweep, warmer/colder and signal graph. */
@Composable
fun WifiFinderScreen(
    bssid: String,
    ap: WifiAp?,
    connected: Boolean,
    throttled: Boolean,
    onBack: () -> Unit,
    playTone: (Int) -> Unit,
    stopTone: () -> Unit
) {
    val finder = rememberSignalFinder(
        key = WifiScanner.key(bssid),
        samples = WifiScanner.samples,
        initialHistory = { WifiScanner.history(bssid) },
        initialRssi = ap?.rssi,
        playTone = playTone,
        stopTone = stopTone,
        staleAfterMs = 45_000 // Android may allow only one Wi-Fi scan every 30 seconds.
    )
    FinderScaffold("Find “${ap?.displayName ?: bssid}”", onBack) {
        Card(Modifier.fillMaxWidth()) {
            Text(
                if (connected) {
                    "This is the network this phone is connected to, so the reading updates every few seconds. " +
                        "Wi-Fi readings come in more slowly than Bluetooth ones: take about 30 seconds for a full sweep."
                } else {
                    "Android lets apps scan for Wi-Fi only four times every two minutes, so this reading updates slowly. " +
                        "Walk a few steps, then wait for it to change." +
                        (if (throttled) " For live readings, turn off Settings › Developer options › Wi-Fi scan throttling." else "")
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(12.dp)
            )
        }

        SignalFinderCards(finder) { "Stronger (closer to 0) means closer" }

        ap?.let {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Network", style = MaterialTheme.typography.titleSmall)
                    Text("Channel ${it.channel} (${WifiBand.bandLabel(it.frequencyMhz)}) · ${it.widthMhz} MHz wide", style = MaterialTheme.typography.bodySmall)
                    Text("BSSID: ${it.bssid}", style = MaterialTheme.typography.bodySmall)
                    it.channelUtilization?.let { u -> Text("Channel busy: $u%", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}
