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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.domain.DeviceCategory
import com.stpaulmesh.bluepulse.domain.signalBars
import com.stpaulmesh.bluepulse.ui.theme.TrackerAccent

private fun lineIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(pathData),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ).build()

private val BluetoothIcon = lineIcon("Bluetooth", "M6.5 7.5 L17 16.5 L12 21 V3 L17 7.5 L6.5 16.5")
private val AudioIcon = lineIcon("Audio", "M4 15 V12 A8 8 0 0 1 20 12 V15 M4 14 H7 V20 H5 A1 1 0 0 1 4 19 Z M20 14 H17 V20 H19 A1 1 0 0 0 20 19 Z")
private val WatchIcon = lineIcon("Watch", "M7 12 A5 5 0 1 0 17 12 A5 5 0 1 0 7 12 M9 7 L10 2.5 H14 L15 7 M9 17 L10 21.5 H14 L15 17")
private val ComputerIcon = lineIcon("Computer", "M3 4 H21 V16 H3 Z M12 16 V20 M8 20 H16")
private val PhoneIcon = lineIcon("Phone", "M8 2.5 H16 A1 1 0 0 1 17 3.5 V20.5 A1 1 0 0 1 16 21.5 H8 A1 1 0 0 1 7 20.5 V3.5 A1 1 0 0 1 8 2.5 Z M11 18.5 H13")
private val BeaconIcon = lineIcon("Beacon", "M11 12 A1 1 0 1 0 13 12 A1 1 0 1 0 11 12 M8 8 A5.6 5.6 0 0 0 8 16 M16 8 A5.6 5.6 0 0 1 16 16 M5 5 A9.9 9.9 0 0 0 5 19 M19 5 A9.9 9.9 0 0 1 19 19")
private val SensorIcon = lineIcon("Sensor", "M9 13.5 V5 A3 3 0 0 1 15 5 V13.5 A5 5 0 1 1 9 13.5 Z M12 9 V17 M11.5 17.5 H12.5")
private val MeshIcon = lineIcon("Mesh", "M10 5 A2 2 0 1 0 14 5 A2 2 0 1 0 10 5 M3 18 A2 2 0 1 0 7 18 A2 2 0 1 0 3 18 M17 18 A2 2 0 1 0 21 18 A2 2 0 1 0 17 18 M11 7 L6 16 M13 7 L18 16 M7 18 H17")
private val TagIcon = lineIcon("Tracker", "M12 21.5 C12 21.5 5 15 5 9.5 A7 7 0 0 1 19 9.5 C19 15 12 21.5 12 21.5 Z M9.8 9.5 A2.2 2.2 0 1 0 14.2 9.5 A2.2 2.2 0 1 0 9.8 9.5")

private fun DeviceCategory.icon(): ImageVector = when (this) {
    DeviceCategory.TRACKER -> TagIcon
    DeviceCategory.SENSOR -> SensorIcon
    DeviceCategory.BEACON -> BeaconIcon
    DeviceCategory.MESH -> MeshIcon
    DeviceCategory.AUDIO -> AudioIcon
    DeviceCategory.WATCH -> WatchIcon
    DeviceCategory.COMPUTER -> ComputerIcon
    DeviceCategory.PHONE -> PhoneIcon
    DeviceCategory.OTHER -> BluetoothIcon
}

/** A device's kind as an icon in a tinted circle. */
@Composable
fun DeviceIcon(category: DeviceCategory) {
    val tint = when (category) {
        DeviceCategory.TRACKER -> TrackerAccent
        DeviceCategory.BEACON -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(color = tint.copy(alpha = 0.15f), shape = CircleShape, modifier = Modifier.size(40.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(category.icon(), contentDescription = category.label, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

/** Four rising bars, filled up to the signal's strength. */
@Composable
fun SignalBars(rssi: Int, modifier: Modifier = Modifier) {
    val bars = signalBars(rssi)
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
    Canvas(modifier.size(22.dp, 16.dp).semantics { contentDescription = "Signal: $bars of 4 bars" }) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * 3) / 4
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4
            drawRoundRect(
                color = if (i < bars) on else off,
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
        }
    }
}
