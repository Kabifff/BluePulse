/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.domain

/** One battery reading of one device (or one earbud, or a charging case). */
data class BatteryReading(
    /** What was measured: a Bluetooth address, or "earbuds:AirPods Pro:Left". */
    val key: String,
    val label: String,
    val timeMs: Long,
    val percent: Int,
    val charging: Boolean = false
)

/** A charge: when the level started rising, and from what to what. */
data class ChargeEvent(val startMs: Long, val endMs: Long, val fromPercent: Int, val toPercent: Int)

data class BatterySummary(
    val key: String,
    val label: String,
    val latest: BatteryReading,
    /** Average drain over the current discharge, in percent per hour; null until there's enough data. */
    val drainPerHour: Double?,
    /** Rough time left at that rate, in hours. */
    val hoursLeft: Double?,
    val charges: List<ChargeEvent>
)

object BatteryStats {
    /** A discharge must span this long before a rate is worth showing. */
    private const val MIN_SPAN_MS = 20 * 60_000L
    /** Gaps longer than this (device off, out of range) split a discharge. */
    private const val MAX_GAP_MS = 6 * 60 * 60_000L

    /**
     * Whether to store [next] after [previous] of the same key: only changes, plus a reading every
     * [keepAliveMs] so the chart shows the device was still around.
     */
    fun worthStoring(previous: BatteryReading?, next: BatteryReading, keepAliveMs: Long = 30 * 60_000L): Boolean =
        previous == null || previous.percent != next.percent || previous.charging != next.charging ||
            next.timeMs - previous.timeMs >= keepAliveMs

    /** True when the level has just dropped below [threshold] while not charging. */
    fun crossedBelow(previous: BatteryReading?, next: BatteryReading, threshold: Int): Boolean =
        !next.charging && next.percent < threshold && (previous == null || previous.percent >= threshold || previous.charging)

    /** [readings] are of one key, oldest first. */
    fun summarize(readings: List<BatteryReading>): BatterySummary? {
        val latest = readings.lastOrNull() ?: return null
        val drain = drainPerHour(readings)
        return BatterySummary(
            key = latest.key,
            label = latest.label,
            latest = latest,
            drainPerHour = drain,
            hoursLeft = drain?.takeIf { it > 0.05 && !latest.charging }?.let { latest.percent / it },
            charges = charges(readings)
        )
    }

    /** Slope of the current discharge (latest run of non-rising, non-charging readings). */
    fun drainPerHour(readings: List<BatteryReading>): Double? {
        if (readings.size < 2 || readings.last().charging) return null
        var start = readings.size - 1
        while (start > 0) {
            val a = readings[start - 1]
            val b = readings[start]
            if (a.charging || b.percent > a.percent || b.timeMs - a.timeMs > MAX_GAP_MS) break
            start--
        }
        val first = readings[start]
        val last = readings.last()
        val span = last.timeMs - first.timeMs
        if (span < MIN_SPAN_MS || first.percent == last.percent && span < 2 * MIN_SPAN_MS) return null
        return (first.percent - last.percent) * 3_600_000.0 / span
    }

    /** Charges: runs where the level rose (or the device said it was charging) by at least 5 points. */
    fun charges(readings: List<BatteryReading>): List<ChargeEvent> {
        val out = mutableListOf<ChargeEvent>()
        var i = 1
        while (i < readings.size) {
            val prev = readings[i - 1]
            val cur = readings[i]
            if (cur.percent > prev.percent || cur.charging) {
                val start = prev
                var end = cur
                var j = i + 1
                while (j < readings.size && (readings[j].percent >= end.percent || readings[j].charging)) {
                    end = readings[j]
                    j++
                }
                if (end.percent - start.percent >= 5) out += ChargeEvent(start.timeMs, end.timeMs, start.percent, end.percent)
                i = j
            } else {
                i++
            }
        }
        return out
    }
}
