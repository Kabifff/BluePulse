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
import org.junit.Test

class SteadySignalTest {
    @Test fun smallJumpsKeepTheOrder() {
        val s = SteadySignal(step = 5)
        s.update(mapOf("a" to -60, "b" to -62))
        // b reads a little stronger for a moment
        assertEquals(mapOf("a" to -60, "b" to -62), s.update(mapOf("a" to -63, "b" to -59)))
    }

    @Test fun aRealMoveCounts() {
        val s = SteadySignal(step = 5)
        s.update(mapOf("a" to -60, "b" to -62))
        assertEquals(-55, s.update(mapOf("a" to -60, "b" to -55)).getValue("b"))
        // Many small steps add up to one too.
        for (r in -61 downTo -70) s.update(mapOf("a" to r, "b" to -55))
        assertEquals(-70, s.update(mapOf("a" to -70, "b" to -55)).getValue("a"))
    }

    @Test fun forgetsDevicesThatLeft() {
        val s = SteadySignal(step = 5)
        s.update(mapOf("a" to -60))
        assertEquals(emptyMap<String, Int>(), s.update(emptyMap()))
        assertEquals("back with a fresh reading", -58, s.update(mapOf("a" to -58)).getValue("a"))
    }
}
