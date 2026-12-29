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

import com.stpaulmesh.bluepulse.data.RssiPoint
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** How the vibration finder pulses: short buzzes that come faster as the signal gets stronger. */
object VibrationPulse {
    const val BUZZ_MS = 40L
    const val SLOWEST_MS = 1_600L
    const val FASTEST_MS = 160L
    /** No Bluetooth reading for this long: stay still rather than keep buzzing on old news. */
    const val STALE_MS = 10_000L

    private const val FAR = -95
    private const val NEAR = -45
    private const val SMOOTH_MS = 1_500L

    /** Time from one buzz to the next. Each dB shortens it by the same share, so steps feel even. */
    fun intervalMs(rssi: Int): Long {
        val closeness = (rssi.coerceIn(FAR, NEAR) - FAR).toDouble() / (NEAR - FAR)
        return (SLOWEST_MS * (FASTEST_MS.toDouble() / SLOWEST_MS).pow(closeness)).roundToLong()
    }

    /** The signal to pulse for: the average of the last moments, since single readings jump. Null when it's gone quiet. */
    fun level(history: List<RssiPoint>, nowMs: Long, staleAfterMs: Long = STALE_MS): Int? {
        val last = history.lastOrNull() ?: return null
        if (nowMs - last.timeMs > staleAfterMs) return null
        return history.takeLastWhile { last.timeMs - it.timeMs <= SMOOTH_MS }.map { it.rssi }.average().roundToInt()
    }
}
