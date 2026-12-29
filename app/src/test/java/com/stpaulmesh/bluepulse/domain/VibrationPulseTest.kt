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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VibrationPulseTest {
    private fun points(vararg p: Pair<Long, Int>) = p.map { (t, r) -> RssiPoint("a", t, r) }

    @Test fun strongerIsAlwaysFaster() {
        val intervals = (-95..-45).map(VibrationPulse::intervalMs)
        assertTrue(intervals.zipWithNext().all { (a, b) -> b < a })
        assertEquals(VibrationPulse.SLOWEST_MS, intervals.first())
        assertEquals(VibrationPulse.FASTEST_MS, intervals.last())
        assertEquals(VibrationPulse.SLOWEST_MS, VibrationPulse.intervalMs(-120))
        assertEquals(VibrationPulse.FASTEST_MS, VibrationPulse.intervalMs(-20))
    }

    @Test fun buzzesNeverRunTogether() {
        assertTrue(VibrationPulse.FASTEST_MS >= VibrationPulse.BUZZ_MS * 2)
    }

    @Test fun levelAveragesTheLastMoments() {
        // The first reading is too old to count.
        assertEquals(-65, VibrationPulse.level(points(1_000L to -90, 5_000L to -60, 5_500L to -70), 6_000))
    }

    @Test fun quietWithoutAFreshReading() {
        assertNull(VibrationPulse.level(emptyList(), 6_000))
        assertEquals(-60, VibrationPulse.level(points(1_000L to -60), 11_000))
        assertNull(VibrationPulse.level(points(1_000L to -60), 11_001))
        assertEquals(-60, VibrationPulse.level(points(1_000L to -60), 31_000, staleAfterMs = 45_000))
    }
}
