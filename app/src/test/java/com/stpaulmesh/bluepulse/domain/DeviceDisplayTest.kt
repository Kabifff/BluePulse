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
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceDisplayTest {
    private fun category(name: String?, classicType: String? = null, tracker: TrackerType = TrackerType.STANDARD_BLE, beacon: Boolean = false) =
        DeviceCategory.of(tracker, beacon, classicType, name)

    @Test fun distancesGetCoarserFartherAway() {
        assertNull(roughDistance(-1.0))
        assertEquals("under 1\u00A0m", roughDistance(0.49))
        assertEquals("about 3\u00A0m", roughDistance(3.11))
        assertEquals("about 9\u00A0m", roughDistance(9.49))
        assertEquals("about 10\u00A0m", roughDistance(9.5))
        assertEquals("about 15\u00A0m", roughDistance(13.81))
        assertEquals("about 25\u00A0m", roughDistance(27.49))
        assertEquals("about 30\u00A0m", roughDistance(27.5))
        assertEquals("about 60\u00A0m", roughDistance(58.2))
    }

    @Test fun signalFillsBars() {
        assertEquals(listOf(4, 4, 3, 2, 1, 0), listOf(-48, -60, -61, -80, -90, -91).map(::signalBars))
    }

    @Test fun categoryFromWhatTheDeviceSays() {
        assertEquals(DeviceCategory.TRACKER, category("Bose", tracker = TrackerType.TILE))
        assertEquals(DeviceCategory.BEACON, category(null, beacon = true))
        assertEquals(DeviceCategory.AUDIO, category("Car", classicType = "Audio / video"))
        assertEquals(DeviceCategory.OTHER, category(null))
    }

    @Test fun sensorsComeBeforeBeacons() {
        assertEquals(DeviceCategory.SENSOR, DeviceCategory.of(TrackerType.STANDARD_BLE, true, null, "GVH5075_2762", isSensor = true))
        assertEquals(DeviceCategory.TRACKER, DeviceCategory.of(TrackerType.TILE, false, null, null, isSensor = true))
    }

    @Test fun agoTurnsToMinutes() {
        assertEquals("0s ago", shortAgo(-5))
        assertEquals("119s ago", shortAgo(119_999))
        assertEquals("2\u00A0min ago", shortAgo(120_000))
    }

    @Test fun categoryFromTheName() {
        for (n in listOf("Galaxy Buds2 Pro", "Pixel Buds Pro", "JBL Flip 6", "LE-Bose QC45", "WH-1000XM5")) assertEquals(n, DeviceCategory.AUDIO, category(n))
        for (n in listOf("Pixel Watch 2", "Galaxy Watch6")) assertEquals(n, DeviceCategory.WATCH, category(n))
        assertEquals(DeviceCategory.COMPUTER, category("DESKTOP-GARAGE"))
        assertEquals(DeviceCategory.PHONE, category("Pixel 8"))
        for (n in listOf("Heltec V3", "Watchdog", "Kitchen thermometer")) assertEquals(n, DeviceCategory.OTHER, category(n))
    }

    @Test fun makersLoseTheirLegalForm() {
        assertEquals("Samsung", shortMaker("Samsung Electronics Co. Ltd."))
        assertEquals("Tile", shortMaker("Tile, Inc."))
        assertEquals("Kontakt Micro-Location", shortMaker("Kontakt Micro-Location Sp. z o.o."))
        assertEquals("Nordic Semiconductor", shortMaker("Nordic Semiconductor ASA"))
        assertEquals("Cisco", shortMaker("Cisco"))
        assertEquals("Google", shortMaker("Google"))
    }
}
