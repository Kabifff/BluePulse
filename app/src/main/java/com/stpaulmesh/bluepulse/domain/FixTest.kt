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

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Before/after test: measure how many Bluetooth packets get through, change one thing, measure again.

/** What one device got through: packets in each block of the measurement, and how strong they were. */
data class HeardDevice(val packets: List<Int>, val meanRssi: Double) {
    val total: Int get() = packets.sum()
}

/** One finished measurement. */
data class FixReading(
    val timeMs: Long,
    /** Length of each block, in seconds. */
    val blockSeconds: List<Double>,
    val devices: Map<String, HeardDevice>,
    /** The Wi-Fi around at the time, in words, so a router change shows up in the result. */
    val wifi: List<String> = emptyList()
) {
    val seconds: Double get() = blockSeconds.sum()
    val packetsPerSecond: Double get() = devices.values.sumOf { it.total } / seconds
}

/**
 * Collects one measurement while the scan runs. Only time that counts is used: [tick] says once a second
 * whether the scan was running normally, and what arrived since the last tick is kept or dropped with it.
 */
class FixProbe(private val startMs: Long) {
    private class Tally(blocks: Int) {
        val packets = IntArray(blocks)
        var rssiSum = 0L
    }

    private val pending = HashMap<String, IntArray>() // packets, RSSI sum
    private val devices = HashMap<String, Tally>()
    private val blockSeconds = DoubleArray(BLOCKS)
    private var block = 0
    private var lastTickMs = 0L

    /** False while time isn't counting: settling in, scan stopped, or screen off. */
    var counting = false
        @Synchronized get
        private set

    @get:Synchronized val measuredSeconds: Double get() = blockSeconds.sum()
    @get:Synchronized val done: Boolean get() = block >= BLOCKS

    @Synchronized
    fun record(address: String, rssi: Int) {
        if (block >= BLOCKS) return
        val p = pending.getOrPut(address) { IntArray(2) }
        p[0]++
        p[1] += rssi
    }

    @Synchronized
    fun tick(nowMs: Long, valid: Boolean) {
        val gap = nowMs - lastTickMs
        // The interval has to lie entirely after settling in. A long gap means the scan or the app was held up.
        val usable = valid && lastTickMs >= startMs + SETTLE_MS && gap in 1..MAX_GAP_MS
        lastTickMs = nowMs
        counting = usable
        if (usable && block < BLOCKS) {
            pending.forEach { (address, p) ->
                val t = devices.getOrPut(address) { Tally(BLOCKS) }
                t.packets[block] += p[0]
                t.rssiSum += p[1]
            }
            blockSeconds[block] += gap / 1000.0
            if (blockSeconds[block] >= BLOCK_SECONDS) block++
        }
        pending.clear()
    }

    /** Null until [done]. */
    @Synchronized
    fun reading(nowMs: Long, wifi: List<String>): FixReading? {
        if (block < BLOCKS) return null
        return FixReading(
            nowMs, blockSeconds.toList(),
            devices.mapValues { (_, t) -> HeardDevice(t.packets.toList(), t.rssiSum.toDouble() / t.packets.sum()) },
            wifi
        )
    }

    companion object {
        const val BLOCKS = 6
        const val BLOCK_SECONDS = 10.0
        const val TOTAL_SECONDS = BLOCKS * BLOCK_SECONDS
        /** Time to put the phone down after tapping the button. */
        const val SETTLE_MS = 5_000L
        private const val MAX_GAP_MS = 3_000L
    }
}

enum class FixVerdict { BETTER, WORSE, SAME, UNCLEAR, TOO_FEW }

data class FixResult(
    val verdict: FixVerdict,
    /** Devices heard both times, the only ones compared. */
    val compared: Int,
    /** Devices heard only once: they came, left or changed address, so they say nothing about the fix. */
    val leftOut: Int,
    /** Change in packets that got through, in percent, and the range it's likely in. */
    val changePercent: Int = 0,
    val lowPercent: Int = 0,
    val highPercent: Int = 0,
    val beforePerSecond: Double = 0.0,
    val afterPerSecond: Double = 0.0,
    /** How much stronger (+) or weaker (−) the same devices were the second time. */
    val signalShiftDb: Int = 0
) {
    /** Something was moved, and that changes reception whatever else was done. */
    val moved: Boolean get() = abs(signalShiftDb) >= FixComparison.MOVED_DB
}

/**
 * Compares two measurements. The number of packets in the air changes whenever a device arrives or leaves,
 * so only devices heard both times are compared, each with itself. The change is their weighted average,
 * with a margin of error from three things: chance (few packets), devices disagreeing with each other, and
 * reception going up and down during a measurement. A change that could be chance isn't called a change.
 */
object FixComparison {
    const val MIN_DEVICES = 3
    const val MOVED_DB = 6
    private const val MIN_PACKETS = 10
    private const val MIN_CHANGE = 0.10
    /** A range that stays inside this (a factor, up or down) counts as no real change. */
    private const val SAME_WITHIN = 1.25
    /** 95% t-values for 2, 3, 4… degrees of freedom: few devices need a wider margin. */
    private val T95 = doubleArrayOf(4.30, 3.18, 2.78, 2.57, 2.45, 2.36, 2.31, 2.26, 2.23)
    private const val T_BLOCKS = 2.57

    /** Enough devices to compare with later. */
    fun usable(r: FixReading): Boolean = r.devices.values.count { it.total >= MIN_PACKETS } >= MIN_DEVICES

    fun compare(before: FixReading, after: FixReading): FixResult {
        val both = before.devices.keys.intersect(after.devices.keys)
            .filter { before.devices.getValue(it).total + after.devices.getValue(it).total >= 2 * MIN_PACKETS }
        val leftOut = (before.devices.keys + after.devices.keys).size - both.size
        if (both.size < MIN_DEVICES) return FixResult(FixVerdict.TOO_FEW, both.size, leftOut)
        val pairs = both.map { before.devices.getValue(it) to after.devices.getValue(it) }

        // Each device's change on a log scale, so half and double are equally far from no change.
        val change = pairs.map { (b, a) -> ln((a.total + 0.5) / after.seconds) - ln((b.total + 0.5) / before.seconds) }
        val chance = pairs.map { (b, a) -> 1 / (a.total + 0.5) + 1 / (b.total + 0.5) }
        val spread = disagreement(change, chance)
        val weights = chance.map { 1 / (it + spread) }
        val mean = weighted(change, weights)
        val t = T95[(both.size - 2).coerceIn(1, T95.size) - 1]
        val deviceMargin = t * sqrt(1 / weights.sum())
        val timeMargin = T_BLOCKS * sqrt(unevenness(pairs.map { it.first }, before) + unevenness(pairs.map { it.second }, after))
        val margin = sqrt(deviceMargin * deviceMargin + timeMargin * timeMargin)
        val low = mean - margin
        val high = mean + margin

        val shifts = pairs.map { (b, a) -> a.meanRssi - b.meanRssi }.sorted()
        return FixResult(
            verdict = when {
                low > 0 && exp(mean) - 1 >= MIN_CHANGE -> FixVerdict.BETTER
                high < 0 && 1 - exp(mean) >= MIN_CHANGE -> FixVerdict.WORSE
                low > -ln(SAME_WITHIN) && high < ln(SAME_WITHIN) -> FixVerdict.SAME
                else -> FixVerdict.UNCLEAR
            },
            compared = both.size,
            leftOut = leftOut,
            changePercent = percent(mean),
            lowPercent = percent(low),
            highPercent = percent(high),
            beforePerSecond = pairs.sumOf { it.first.total } / before.seconds,
            afterPerSecond = pairs.sumOf { it.second.total } / after.seconds,
            signalShiftDb = ((shifts[(shifts.size - 1) / 2] + shifts[shifts.size / 2]) / 2).roundToInt()
        )
    }

    private fun percent(log: Double) = ((exp(log.coerceAtMost(3.0)) - 1) * 100).roundToInt()

    private fun weighted(x: List<Double>, w: List<Double>) = x.indices.sumOf { x[it] * w[it] } / w.sum()

    /** How far devices differ from each other beyond chance (DerSimonian and Laird's between-study variance). */
    private fun disagreement(x: List<Double>, chance: List<Double>): Double {
        val w = chance.map { 1 / it }
        val m = weighted(x, w)
        val q = x.indices.sumOf { w[it] * (x[it] - m) * (x[it] - m) }
        return ((q - (x.size - 1)) / (w.sum() - w.sumOf { it * it } / w.sum())).coerceAtLeast(0.0)
    }

    /** How much reception rose and fell between blocks beyond chance, as the relative variance of the average. */
    private fun unevenness(devices: List<HeardDevice>, r: FixReading): Double {
        val rates = r.blockSeconds.indices.map { i -> devices.sumOf { it.packets[i] } / r.blockSeconds[i] }
        val mean = rates.average()
        if (mean <= 0) return 0.0
        val variance = rates.sumOf { (it - mean) * (it - mean) } / (rates.size - 1)
        val byChance = mean / r.blockSeconds.average()
        return (variance - byChance).coerceAtLeast(0.0) / (mean * mean) / rates.size
    }
}

/** The Wi-Fi facts worth comparing, such as the channel a router is on. */
fun wifiFacts(report: SourcesReport): List<String> = buildList {
    val own = report.ownLink
    val router = report.wifi24.filter { it.bssid in report.ownBssids }.maxByOrNull { it.rssi }
    if (own != null) add("This phone's Wi-Fi: ${WifiBand.bandLabel(own.frequencyMhz)}")
    if (router != null) add("Your router on 2.4 GHz: channel ${router.channel}, ${router.widthMhz} MHz wide")
    if (report.wifi24.isNotEmpty()) add("Wi-Fi networks on 2.4 GHz: ${report.wifi24.size}")
}
