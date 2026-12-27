/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoConnectOrderTest {
    @Test
    fun movingSkipsDevicesTheScreenDoesNotShow() {
        // "gone" is no longer paired, so the screen shows a, b.
        assertEquals(listOf("b", "gone", "a"), listOf("a", "gone", "b").swap("b", "a"))
    }
}
