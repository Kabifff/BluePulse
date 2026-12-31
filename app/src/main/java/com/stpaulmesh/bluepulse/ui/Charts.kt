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

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stpaulmesh.bluepulse.data.RssiPoint
import java.util.Locale

/** What every chart's axes are drawn with. */
internal class ChartInk(private val measurer: TextMeasurer, private val text: TextStyle, private val grid: Color) {
    /**
     * Draws the gridlines with their labels on the left, and the labels underneath, and returns the space left for the data.
     * [rows] go from 0 (top) to 1 (bottom), [columns] from 0 (left) to 1 (right). A label that would run into the one
     * before it is left out; the first and last always show.
     */
    fun DrawScope.axes(rows: List<Pair<Float, String>>, columns: List<Pair<Float, String>> = emptyList()): Rect {
        val side = rows.map { measurer.measure(it.second, text) }
        val under = columns.map { measurer.measure(it.second, text) }
        val gap = 6.dp.toPx()
        val half = (side.maxOfOrNull { it.size.height } ?: 0) / 2f
        val plot = Rect(
            left = (side.maxOfOrNull { it.size.width } ?: 0) + gap,
            top = half,
            right = size.width,
            bottom = size.height - half - (under.maxOfOrNull { it.size.height + 2.dp.toPx() } ?: 0f)
        )
        rows.forEachIndexed { i, (at, _) ->
            val y = plot.top + plot.height * at
            drawLine(grid, Offset(plot.left, y), Offset(plot.right, y), strokeWidth = 1.dp.toPx())
            drawText(side[i], topLeft = Offset(plot.left - gap - side[i].size.width, y - side[i].size.height / 2f))
        }
        fun left(i: Int) = (plot.left + plot.width * columns[i].first - under[i].size.width / 2f)
            .coerceIn(0f, (size.width - under[i].size.width).coerceAtLeast(0f))
        var used = Float.NEGATIVE_INFINITY
        columns.indices.forEach { i ->
            val x = left(i)
            val edge = i == 0 || i == columns.lastIndex
            if (edge || (x >= used + gap && x + under[i].size.width + gap <= left(columns.lastIndex))) {
                drawText(under[i], topLeft = Offset(x, size.height - under[i].size.height))
                used = x + under[i].size.width
            }
        }
        return plot
    }
}

@Composable
internal fun rememberChartInk(): ChartInk {
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    return remember(measurer, label, grid) { ChartInk(measurer, TextStyle(fontSize = 10.sp, color = label), grid) }
}

/** A line with a soft fill under it. Each run in [runs] is drawn on its own, so a gap in the readings stays a gap. */
internal fun DrawScope.filledLine(runs: List<List<Offset>>, color: Color, plot: Rect) {
    val fill = Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.03f)), plot.top, plot.bottom)
    runs.forEach { run ->
        if (run.size < 2) {
            run.firstOrNull()?.let { drawCircle(color, 1.5.dp.toPx(), it) }
            return@forEach
        }
        val line = Path().apply { run.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        val area = Path().apply {
            addPath(line)
            lineTo(run.last().x, plot.bottom)
            lineTo(run.first().x, plot.bottom)
            close()
        }
        drawPath(area, fill)
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The time under a chart: hours for a day or so, dates for longer. [endLabel] stands in for the last one, such as "now". */
internal fun timeColumns(context: Context, fromMs: Long, toMs: Long, endLabel: String? = null): List<Pair<Float, String>> {
    val flags = if (toMs - fromMs <= 36 * 3_600_000L) DateUtils.FORMAT_SHOW_TIME
    else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR
    fun label(t: Long) = DateUtils.formatDateTime(context, t, flags)
    val all = listOf(0f to label(fromMs), 0.5f to label((fromMs + toMs) / 2), 1f to (endLabel ?: label(toMs)))
    return all.distinctBy { it.second }
}

/** The same graph in words, for a screen reader. */
internal fun signalInWords(rssi: List<Int>, seconds: Long): String {
    if (rssi.isEmpty()) return "Signal graph: nothing heard in the last $seconds seconds"
    val third = (rssi.size / 3).coerceAtLeast(1)
    val change = rssi.takeLast(third).average() - rssi.take(third).average()
    val trend = when {
        rssi.size < 3 -> ""
        change >= 4 -> ", getting stronger"
        change <= -4 -> ", getting weaker"
        else -> ", steady"
    }
    return "Signal graph, last $seconds seconds: now ${rssi.last()} dBm, between ${rssi.min()} and ${rssi.max()}$trend"
}

/** Signal strength over the last [windowMs], scaled from -100 to -30 dBm. */
@Composable
fun RssiChart(points: List<RssiPoint>, windowMs: Long = 60_000, nowMs: Long = System.currentTimeMillis()) {
    val line = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val ink = rememberChartInk()
    val visible = points.filter { nowMs - it.timeMs <= windowMs }
    val spoken = signalInWords(visible.map { it.rssi }, windowMs / 1000)
    Column {
        Canvas(Modifier.fillMaxWidth().height(136.dp).semantics { contentDescription = spoken }) {
            fun share(rssi: Int) = 1f - (rssi + 100).coerceIn(0, 70) / 70f
            val plot = with(ink) {
                axes(
                    listOf(-50, -70, -90).map { share(it) to "−${-it}" },
                    listOf(0f to "${windowMs / 1000} s ago", 0.5f to "${windowMs / 2000} s ago", 1f to "now")
                )
            }
            val line2d = visible.map {
                Offset(plot.left + plot.width * (1f - (nowMs - it.timeMs).coerceAtLeast(0).toFloat() / windowMs), plot.top + plot.height * share(it.rssi))
            }
            if (line2d.isEmpty()) return@Canvas
            filledLine(listOf(line2d), line, plot)
            drawCircle(surface, 5.dp.toPx(), line2d.last())
            drawCircle(line, 3.5.dp.toPx(), line2d.last())
        }
        Text("Signal in dBm: higher is stronger", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

val PlotColors = listOf(Color(0xFF42A5F5), Color(0xFFEF5350), Color(0xFF66BB6A))

/** A number short enough for an axis: "1012", "23.5", "0.042". */
internal fun axisNumber(v: Float): String = when {
    v == 0f -> "0"
    kotlin.math.abs(v) >= 100_000 || kotlin.math.abs(v) < 0.001f -> String.format(Locale.getDefault(), "%.1e", v)
    kotlin.math.abs(v) >= 100 -> String.format(Locale.getDefault(), "%.0f", v)
    kotlin.math.abs(v) >= 1 -> String.format(Locale.getDefault(), "%.1f", v)
    else -> String.format(Locale.getDefault(), "%.3f", v)
}

/** Auto-scaled multi-series line chart (used by the serial plotter), with each series' latest number underneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LineChart(series: List<List<Float>>, modifier: Modifier = Modifier.fillMaxWidth().height(160.dp)) {
    val ink = rememberChartInk()
    val latest = series.mapIndexedNotNull { i, v -> v.lastOrNull()?.let { i to axisNumber(it) } }
    val spoken = if (latest.isEmpty()) "Plot: no numbers yet" else "Plot. Latest: " + latest.joinToString(", ") { it.second }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(modifier.semantics { contentDescription = spoken }) {
            val all = series.flatten().filter { it.isFinite() }
            if (all.size < 2) return@Canvas
            var min = all.min()
            var max = all.max()
            if (max - min < 1e-6f) {
                min -= 1f
                max += 1f
            }
            val plot = with(ink) { axes(listOf(0f to axisNumber(max), 0.5f to axisNumber(min + (max - min) / 2), 1f to axisNumber(min))) }
            val maxLen = series.maxOf { it.size }.coerceAtLeast(2)
            series.forEachIndexed { s, values ->
                if (values.size < 2) return@forEachIndexed
                val path = Path()
                var pen = false
                values.forEachIndexed { i, v ->
                    if (!v.isFinite()) { pen = false; return@forEachIndexed }
                    val x = plot.left + plot.width * i / (maxLen - 1)
                    val y = plot.top + plot.height * (1f - (v - min) / (max - min))
                    if (pen) path.lineTo(x, y) else path.moveTo(x, y)
                    pen = true
                }
                drawPath(path, PlotColors[s % PlotColors.size], style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
            }
        }
        if (latest.size > 1) {
            // The chart has already said these.
            FlowRow(Modifier.quiet(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                latest.forEach { (i, value) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Surface(Modifier.size(8.dp), color = PlotColors[i % PlotColors.size], shape = CircleShape) {}
                        Text("${i + 1}: $value", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
