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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.ui.theme.LevelLow

@Composable
fun DeviceProximityRadar(rssi: Int) {
    val normalizedSignal = ((rssi + 100).coerceIn(0, 60)) / 60f
    val animated by animateFloatAsState(targetValue = normalizedSignal, animationSpec = tween(600), label = "radar")
    val ring = MaterialTheme.colorScheme.onSurface
    val strong = LevelLow
    val weak = MaterialTheme.colorScheme.primary

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxWidth().padding(16.dp)
    ) {
        Text("Proximity Radar", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
        Spacer(modifier = Modifier.height(12.dp))

        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(200.dp)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2
                drawCircle(color = ring.copy(alpha = 0.10f), radius = radius)
                drawCircle(color = ring.copy(alpha = 0.16f), radius = radius * 0.66f)
                drawCircle(color = ring.copy(alpha = 0.22f), radius = radius * 0.33f)

                drawCircle(
                    color = (if (animated > 0.7f) strong else weak).copy(alpha = 0.55f),
                    radius = radius * animated.coerceAtLeast(0.04f)
                )
            }
            Text(
                text = "$rssi dBm",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                normalizedSignal > 0.7f -> "Very close"
                normalizedSignal > 0.45f -> "Nearby"
                normalizedSignal > 0.2f -> "In the area"
                else -> "Far / weak"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Unspecified
        )
    }
}
