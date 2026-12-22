/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionCompareTest {
    @Test
    fun comparesNumericallyNotAsText() {
        assertTrue(VersionCompare.isNewer("1.10.0", "1.9.3"))
        assertTrue(VersionCompare.isNewer("v1.3.0", "1.2.0"))
        assertTrue(VersionCompare.isNewer("2", "1.99.99"))
        assertFalse(VersionCompare.isNewer("1.2.0", "1.2.0"))
        assertFalse(VersionCompare.isNewer("1.1.9", "1.2.0"))
        assertEquals(0, VersionCompare.compare("1.2", "1.2.0"))
    }

    @Test
    fun releaseBeatsPreReleaseOfTheSameNumber() {
        assertTrue(VersionCompare.isNewer("1.3.0", "1.3.0-beta2"))
        assertFalse(VersionCompare.isNewer("1.3.0-beta2", "1.3.0"))
        assertTrue(VersionCompare.isNewer("1.3.0-beta2", "1.3.0-beta1"))
        assertTrue(VersionCompare.isNewer("1.3.0-beta1", "1.2.0"))
    }
}
