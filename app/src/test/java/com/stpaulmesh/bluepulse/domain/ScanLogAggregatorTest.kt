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

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class) // for org.json
class ScanLogAggregatorTest {
    private val m = 60_000L

    @Test
    fun foldsAMinuteIntoOneEntryAndWritesOnlyFinishedMinutes() {
        val a = ScanLogAggregator()
        a.add("AA", null, -60, 10 * m + 1_000)
        a.add("AA", "Buds", -70, 10 * m + 30_000)
        a.add("BB", null, -80, 10 * m + 40_000)
        assertTrue(a.drain(10 * m + 59_000).isEmpty()) // minute not over yet
        a.add("AA", null, -50, 11 * m + 5_000)
        val done = a.drain(11 * m + 6_000)
        assertEquals(2, done.size)
        val aa = done.first { it.address == "AA" }
        assertEquals(ScanLogEntry(10 * m, "AA", "Buds", 2, -70, -60, -65), aa)
        assertEquals(1, a.drain(11 * m + 6_000, all = true).size)
    }

    @Test
    fun jsonRoundTripAndDeviceTotals() {
        val e = ScanLogEntry(5 * m, "AA", null, 3, -80, -60, -70)
        assertEquals(e, ScanLogEntry.fromJson(JSONObject(e.toJson().toString())))
        val totals = ScanLogAggregator.devices(
            sequenceOf(e, e.copy(minuteMs = 6 * m, name = "Watch", count = 1, maxRssi = -55, avgRssi = -58), e.copy(address = "BB"))
        )
        val aa = totals.first { it.address == "AA" }
        assertEquals(2, aa.minutes)
        assertEquals("Watch", aa.name)
        assertEquals(-55, aa.bestRssi)
        assertEquals(-67, aa.avgRssi) // (3×−70 + 1×−58) / 4
        assertEquals(6 * m, aa.lastMs)
    }
}
