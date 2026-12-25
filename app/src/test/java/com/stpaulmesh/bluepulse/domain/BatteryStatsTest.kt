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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryStatsTest {
    private val h = 3_600_000L
    private fun r(hours: Double, p: Int, charging: Boolean = false) =
        BatteryReading("k", "Headset", (hours * h).toLong(), p, charging)

    @Test
    fun drainRateUsesOnlyTheCurrentDischarge() {
        val list = listOf(r(0.0, 40), r(1.0, 100, true), r(2.0, 90), r(4.0, 70), r(6.0, 50))
        assertEquals(10.0, BatteryStats.drainPerHour(list)!!, 0.01) // 90 → 50 over 4 h
        val s = BatteryStats.summarize(list)!!
        assertEquals(5.0, s.hoursLeft!!, 0.01)
    }

    @Test
    fun noRateWhileChargingOrWithTooLittleData() {
        assertNull(BatteryStats.drainPerHour(listOf(r(0.0, 80), r(0.1, 79))))
        assertNull(BatteryStats.drainPerHour(listOf(r(0.0, 80), r(2.0, 60, charging = true))))
        assertNull(BatteryStats.drainPerHour(listOf(r(0.0, 80))))
    }

    @Test
    fun findsCharges() {
        val list = listOf(r(0.0, 30), r(1.0, 20), r(1.5, 50), r(2.0, 90), r(3.0, 80), r(4.0, 82))
        val charges = BatteryStats.charges(list)
        assertEquals(1, charges.size) // 80 → 82 is too small to count
        assertEquals(20, charges[0].fromPercent)
        assertEquals(90, charges[0].toPercent)
    }

    @Test
    fun storesOnlyChangesAndAKeepAlive() {
        val a = r(0.0, 50)
        assertTrue(BatteryStats.worthStoring(null, a))
        assertFalse(BatteryStats.worthStoring(a, r(0.1, 50)))
        assertTrue(BatteryStats.worthStoring(a, r(0.1, 40)))
        assertTrue(BatteryStats.worthStoring(a, r(0.6, 50))) // 36 min later
    }

    @Test
    fun lowBatteryAlertFiresOncePerDischarge() {
        assertTrue(BatteryStats.crossedBelow(r(0.0, 25), r(1.0, 15), 20))
        assertFalse(BatteryStats.crossedBelow(r(0.0, 15), r(1.0, 10), 20)) // already warned
        assertFalse(BatteryStats.crossedBelow(r(0.0, 25), r(1.0, 15, charging = true), 20))
        assertTrue(BatteryStats.crossedBelow(r(0.0, 10, charging = true), r(1.0, 10), 20)) // unplugged while low
    }
}
