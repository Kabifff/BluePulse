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
internal fun WifiFinderScreen(
    bssid: String,
    ap: WifiAp?,
    connected: Boolean,
    throttled: Boolean,
    onBack: () -> Unit,
    playTone: (Int) -> Unit,
    stopTone: () -> Unit,
    help: FinderHelp = FinderHelp(seen = false, onSeen = {})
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
        FinderCard(
            finder,
            help,
            distance = { null }, // Routers' power varies too much to guess one.
            note = if (connected) "Wi-Fi readings are slow: take about 30 seconds for a full sweep."
            else "Updates only about every 30 seconds. Walk a few steps, then wait for it to change."
        )

        if (!connected) {
            Text(
                "Android lets apps scan for Wi-Fi only four times every two minutes." +
                    (if (throttled) " For live readings, turn off Settings › Developer options › Wi-Fi scan throttling." else ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        FinderDetailCards(finder)

        ap?.let {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Network", style = MaterialTheme.typography.titleSmall, modifier = Modifier.asHeading())
                    Text("Channel ${it.channel} (${WifiBand.bandLabel(it.frequencyMhz)}) · ${it.widthMhz} MHz wide", style = MaterialTheme.typography.bodySmall)
                    Text("BSSID: ${it.bssid}", style = MaterialTheme.typography.bodySmall)
                    it.channelUtilization?.let { u -> Text("Channel busy: $u%", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
}
