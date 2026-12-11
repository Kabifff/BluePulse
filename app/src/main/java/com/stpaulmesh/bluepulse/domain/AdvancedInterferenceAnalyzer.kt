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

import kotlin.math.pow

enum class InterferenceLevel {
    LOW, MEDIUM, HIGH, SEVERE
}

/** One reading used for spectrum analysis. Plain data so it can be unit tested. */
data class RssiSample(
    val address: String,
    val rssi: Int
)

data class SignalPoint(
    val address: String,
    val rssi: Int,
    val estimatedDistanceMeters: Double,
    val timestampMs: Long
)

data class InterferenceReport(
    val level: InterferenceLevel,
    val averageRssi: Double,
    val variance: Double,
    val deviceCount: Int,
    val signalHeatmap: List<SignalPoint>,
    val recommendedAction: String
)

class AdvancedInterferenceAnalyzer {

    /**
     * Rough distance estimate from RSSI. [measuredPower] is the expected RSSI at 1 m.
     * Advertised Tx power is measured at 0 m and is usually positive, so it is not used here.
     */
    fun calculateDistance(rssi: Int, measuredPower: Int = DEFAULT_MEASURED_POWER): Double {
        if (rssi == 0) return -1.0
        val reference = if (measuredPower >= 0) DEFAULT_MEASURED_POWER else measuredPower
        val ratio = rssi * 1.0 / reference
        val meters = if (ratio < 1.0) {
            ratio.pow(10.0)
        } else {
            (0.89976) * ratio.pow(7.7095) + 0.111
        }
        return (meters * 100).toLong() / 100.0
    }

    fun analyze(samples: List<RssiSample>, nowMs: Long = System.currentTimeMillis()): InterferenceReport {
        if (samples.isEmpty()) {
            return InterferenceReport(
                level = InterferenceLevel.LOW,
                averageRssi = 0.0,
                variance = 0.0,
                deviceCount = 0,
                signalHeatmap = emptyList(),
                recommendedAction = "Spectrum clear. No interference sources detected."
            )
        }

        val count = samples.size
        val rssiValues = samples.map { it.rssi }
        val avgRssi = rssiValues.average()

        val sumSquaredDiff = rssiValues.sumOf { (it - avgRssi).pow(2.0) }
        val variance = sumSquaredDiff / count

        val heatmap = samples.map { s ->
            SignalPoint(
                address = s.address,
                rssi = s.rssi,
                estimatedDistanceMeters = calculateDistance(s.rssi),
                timestampMs = nowMs
            )
        }

        val noisyDevices = samples.count { it.rssi > -55 }

        val level = when {
            count > 20 || (variance > 100 && noisyDevices > 5) -> InterferenceLevel.SEVERE
            count > 12 || noisyDevices > 3 -> InterferenceLevel.HIGH
            count > 5 -> InterferenceLevel.MEDIUM
            else -> InterferenceLevel.LOW
        }

        val action = when (level) {
            InterferenceLevel.SEVERE -> "Move away from 2.4 GHz transmitters or dense Wi-Fi/BLE nodes."
            InterferenceLevel.HIGH -> "Multiple strong signals present. Check nearby access points."
            InterferenceLevel.MEDIUM -> "Moderate background activity. Performance should be fine."
            InterferenceLevel.LOW -> "Clear wireless environment."
        }

        return InterferenceReport(
            level = level,
            averageRssi = avgRssi,
            variance = variance,
            deviceCount = count,
            signalHeatmap = heatmap,
            recommendedAction = action
        )
    }

    companion object {
        const val DEFAULT_MEASURED_POWER = -59
    }
}
