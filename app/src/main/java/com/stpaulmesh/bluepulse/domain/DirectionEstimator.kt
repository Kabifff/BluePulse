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

enum class DirectionConfidence(val label: String) {
    NONE("Turn slowly in a full circle"),
    LOW("Weak — try another sweep"),
    MEDIUM("Fair"),
    HIGH("Strong")
}

data class DirectionFix(
    /** Compass-style bearing (0–360°, same reference as the headings fed in) toward the strongest signal. */
    val bearingDeg: Float,
    /** Difference in dB between the strongest and weakest directions after smoothing. */
    val spreadDb: Float,
    /** Fraction of the circle (0–1) that has readings. */
    val coverage: Float,
    val confidence: DirectionConfidence
)

/**
 * Body-shadow direction finding (the "body fade" technique fox hunters use).
 *
 * Hold the phone against your chest and turn in a circle: your body blocks the signal
 * when the target is behind you, so readings are strongest when you face it. Each RSSI
 * reading is filed under the heading you were facing; the heading with the strongest
 * smoothed signal is the direction to walk.
 */
class DirectionEstimator(
    private val binCount: Int = 24,
    private val smoothing: Float = 0.35f,
    private val minCoverage: Float = 0.5f
) {
    private val binSize = 360f / binCount
    private val level = FloatArray(binCount)
    private val samples = IntArray(binCount)

    @Synchronized
    fun reset() {
        level.fill(0f)
        samples.fill(0)
    }

    @Synchronized
    fun addSample(headingDeg: Float, rssi: Int) {
        val b = binOf(headingDeg)
        level[b] = if (samples[b] == 0) rssi.toFloat() else level[b] + smoothing * (rssi - level[b])
        samples[b]++
    }

    @Synchronized
    fun coverage(): Float = samples.count { it > 0 }.toFloat() / binCount

    /** Which bins have readings — for drawing the sweep ring. */
    @Synchronized
    fun coveredBins(): BooleanArray = BooleanArray(binCount) { samples[it] > 0 }

    @Synchronized
    fun estimate(): DirectionFix? {
        val covered = (0 until binCount).filter { samples[it] > 0 }
        if (covered.isEmpty()) return null
        val coverage = covered.size.toFloat() / binCount

        // Circular smoothing over neighbouring bins that have data.
        val smooth = FloatArray(binCount) { Float.NaN }
        for (i in covered) {
            var sum = 0f
            var weight = 0f
            for ((offset, w) in listOf(-1 to 0.25f, 0 to 0.5f, 1 to 0.25f)) {
                val j = (i + offset + binCount) % binCount
                if (samples[j] > 0) {
                    sum += level[j] * w
                    weight += w
                }
            }
            smooth[i] = sum / weight
        }

        val peak = covered.maxBy { smooth[it] }
        val weakest = covered.minOf { smooth[it] }
        val spread = smooth[peak] - weakest

        // Parabolic interpolation between the peak and its neighbours for sub-bin accuracy.
        val left = smooth[(peak - 1 + binCount) % binCount]
        val right = smooth[(peak + 1) % binCount]
        var offset = 0f
        if (!left.isNaN() && !right.isNaN()) {
            val denom = left - 2 * smooth[peak] + right
            if (abs(denom) > 1e-3f) offset = (0.5f * (left - right) / denom).coerceIn(-0.5f, 0.5f)
        }
        val bearing = normalize((peak + 0.5f + offset) * binSize)

        val confidence = when {
            coverage < minCoverage -> DirectionConfidence.NONE
            spread >= 8f -> DirectionConfidence.HIGH
            spread >= 4f -> DirectionConfidence.MEDIUM
            else -> DirectionConfidence.LOW
        }
        return DirectionFix(bearing, spread, coverage, confidence)
    }

    private fun binOf(heading: Float): Int = (normalize(heading) / binSize).toInt().coerceIn(0, binCount - 1)

    companion object {
        fun normalize(deg: Float): Float = ((deg % 360f) + 360f) % 360f

        /** Signed smallest angle from [from] to [to], in -180..180. */
        fun delta(from: Float, to: Float): Float {
            val d = normalize(to - from)
            return if (d > 180f) d - 360f else d
        }
    }
}

enum class Trend(val label: String) { WARMER("Warmer — getting closer"), COLDER("Colder — moving away"), STEADY("Steady") }

/** "Hot/cold" indicator: compares the last few seconds of signal with the few seconds before. */
class SignalTrend(private val windowMs: Long = 3_000, private val thresholdDb: Double = 2.0) {
    private val readings = ArrayDeque<Pair<Long, Int>>()

    @Synchronized
    fun add(timeMs: Long, rssi: Int) {
        readings.addLast(timeMs to rssi)
        while (readings.isNotEmpty() && timeMs - readings.first().first > windowMs * 2) readings.removeFirst()
    }

    @Synchronized
    fun trend(nowMs: Long): Trend {
        val recent = readings.filter { nowMs - it.first <= windowMs }.map { it.second }
        val earlier = readings.filter { nowMs - it.first in (windowMs + 1)..(windowMs * 2) }.map { it.second }
        if (recent.size < 2 || earlier.size < 2) return Trend.STEADY
        val diff = recent.average() - earlier.average()
        return when {
            diff >= thresholdDb -> Trend.WARMER
            diff <= -thresholdDb -> Trend.COLDER
            else -> Trend.STEADY
        }
    }

    @Synchronized
    fun reset() = readings.clear()
}

/** Typical gap between advertisements, from packet arrival times (median of the gaps). */
fun estimateAdvertisingIntervalMs(timestampsMs: List<Long>): Long? {
    if (timestampsMs.size < 4) return null
    val gaps = timestampsMs.sorted().zipWithNext { a, b -> b - a }.filter { it in 5..20_000 }.sorted()
    if (gaps.size < 3) return null
    return gaps[gaps.size / 2]
}
