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

class DirectLinkPolicyTest {
    @Test
    fun neverConnectsToUnsavedDevices() {
        assertFalse(DirectLinkPolicy.shouldConnect(isSaved = false, connectedToPhone = true, silentForMs = 60_000, isScanning = true))
    }

    @Test
    fun connectsAtOnceWhenAlreadyLinkedToThePhone() {
        assertTrue(DirectLinkPolicy.shouldConnect(isSaved = true, connectedToPhone = true, silentForMs = 0, isScanning = false))
    }

    @Test
    fun connectsOnlyAfterTheScannerGoesQuiet() {
        assertFalse(DirectLinkPolicy.shouldConnect(true, false, DirectLinkPolicy.SILENCE_MS - 1, true))
        assertTrue(DirectLinkPolicy.shouldConnect(true, false, DirectLinkPolicy.SILENCE_MS, true))
        // Not scanning: silence means nothing, so don't connect.
        assertFalse(DirectLinkPolicy.shouldConnect(true, false, 60_000, false))
    }

    @Test
    fun closestNeedsAClearWinnerThatIsActuallyClose() {
        assertEquals("A", DirectLinkPolicy.closest(mapOf("A" to -38, "B" to -70, "C" to -82)))
        assertNull(DirectLinkPolicy.closest(mapOf("A" to -40, "B" to -44))) // too similar
        assertNull(DirectLinkPolicy.closest(mapOf("A" to -72))) // not in your hand
        assertEquals("A", DirectLinkPolicy.closest(mapOf("A" to -45)))
        assertNull(DirectLinkPolicy.closest(emptyMap()))
    }
}
