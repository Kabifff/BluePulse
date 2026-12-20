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

class TrackerHandoffTest {
    private val old = "AA:AA:AA:AA:AA:01"
    private val now = 100_000L
    private val quietSince = now - 8_000L

    private fun tile(address: String, firstSeen: Long, rssi: Int, lastSeen: Long = now - 500) =
        HandoffCandidate(address, TrackerType.TILE, firstSeen, lastSeen, rssi)

    private fun find(devices: List<HandoffCandidate>, type: TrackerType = TrackerType.TILE, lastHeard: Long = quietSince) =
        TrackerHandoff.findNewAddress(old, type, lastHeard, -60, devices, now)

    @Test
    fun followsTheSameKindOfTrackerThatAppearsAsTheOldOneGoesQuiet() {
        assertEquals("BB:01", find(listOf(tile(old, 0, -60, quietSince), tile("BB:01", quietSince + 500, -63))))
    }

    @Test
    fun waitsUntilTheTargetHasBeenQuietLongEnough() {
        assertNull(find(listOf(tile("BB:01", now - 1_000, -61)), lastHeard = now - 2_000))
    }

    @Test
    fun ignoresDevicesThatWereAlreadyAroundOrOfAnotherKind() {
        val alreadyThere = tile("BB:01", quietSince - 60_000, -61)
        val airTag = HandoffCandidate("CC:01", TrackerType.AIR_TAG, quietSince + 500, now - 500, -61)
        assertNull(find(listOf(alreadyThere, airTag)))
    }

    @Test
    fun ignoresBigSignalJumpsAndStaleDevices() {
        assertNull(find(listOf(tile("BB:01", quietSince + 500, -85))))
        assertNull(find(listOf(tile("BB:01", quietSince + 500, -61, lastSeen = now - 10_000))))
    }

    @Test
    fun refusesToGuessBetweenTwoSimilarCandidatesButPicksAClearWinner() {
        assertNull(find(listOf(tile("BB:01", quietSince + 500, -62), tile("BB:02", quietSince + 700, -64))))
        assertEquals("BB:01", find(listOf(tile("BB:01", quietSince + 500, -61), tile("BB:02", quietSince + 700, -70))))
    }

    @Test
    fun neverHandsOffOrdinaryDevices() {
        assertNull(find(listOf(tile("BB:01", quietSince + 500, -60)), type = TrackerType.STANDARD_BLE))
    }
}
