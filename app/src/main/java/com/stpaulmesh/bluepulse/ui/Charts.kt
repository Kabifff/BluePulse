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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.data.RssiPoint

/** Signal strength over the last [windowMs], scaled from -100 to -30 dBm. */
@Composable
fun RssiChart(points: List<RssiPoint>, windowMs: Long = 60_000, nowMs: Long = System.currentTimeMillis()) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Column {
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            fun y(rssi: Int) = size.height * (1f - ((rssi + 100).coerceIn(0, 70) / 70f))
            for (level in listOf(-90, -70, -50)) {
                drawLine(grid, Offset(0f, y(level)), Offset(size.width, y(level)), strokeWidth = 1.dp.toPx())
            }
            val visible = points.filter { nowMs - it.timeMs <= windowMs }
            if (visible.size < 2) return@Canvas
            val path = Path()
            visible.forEachIndexed { i, p ->
                val x = size.width * (1f - (nowMs - p.timeMs).toFloat() / windowMs)
                if (i == 0) path.moveTo(x, y(p.rssi)) else path.lineTo(x, y(p.rssi))
            }
            drawPath(path, line, style = Stroke(width = 2.dp.toPx()))
        }
        Row {
            Text(
                "Last ${windowMs / 1000}s • gridlines at −90, −70, −50 dBm",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

val PlotColors = listOf(Color(0xFF42A5F5), Color(0xFFEF5350), Color(0xFF66BB6A))

/** Auto-scaled multi-series line chart (used by the serial plotter). */
@Composable
fun LineChart(series: List<List<Float>>, modifier: Modifier = Modifier.fillMaxWidth().height(160.dp)) {
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Canvas(modifier) {
        val all = series.flatten()
        drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 1.dp.toPx())
        if (all.size < 2) return@Canvas
        var min = all.min()
        var max = all.max()
        if (max - min < 1e-6f) {
            min -= 1f
            max += 1f
        }
        val maxLen = series.maxOf { it.size }.coerceAtLeast(2)
        series.forEachIndexed { s, values ->
            if (values.size < 2) return@forEachIndexed
            val path = Path()
            values.forEachIndexed { i, v ->
                val x = size.width * i / (maxLen - 1)
                val y = size.height * (1f - (v - min) / (max - min))
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, PlotColors[s % PlotColors.size], style = Stroke(width = 2.dp.toPx()))
        }
    }
}
