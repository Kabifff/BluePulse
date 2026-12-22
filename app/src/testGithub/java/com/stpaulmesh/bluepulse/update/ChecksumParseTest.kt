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
import org.junit.Assert.assertNull
import org.junit.Test

class ChecksumParseTest {
    private val a = "a".repeat(64)
    private val b = "B".repeat(64)

    @Test
    fun readsSingleFileAndSumsListFormats() {
        assertEquals(a, GithubAppUpdater.parseChecksum("$a  BluePulse-1.3.0.apk\n", "BluePulse-1.3.0.apk"))
        assertEquals(a, GithubAppUpdater.parseChecksum(a, "BluePulse-1.3.0.apk"))
        val sums = "$b  BluePulse-Setup-1.3.0.exe\n$a  BluePulse-1.3.0.apk\n"
        assertEquals(a, GithubAppUpdater.parseChecksum(sums, "BluePulse-1.3.0.apk"))
        assertEquals("b".repeat(64), GithubAppUpdater.parseChecksum(sums, "BluePulse-Setup-1.3.0.exe"))
    }

    @Test
    fun returnsNullWhenTheApkIsNotListed() {
        assertNull(GithubAppUpdater.parseChecksum("$b  other.exe\n$a  other2.zip\n", "BluePulse-1.3.0.apk"))
        assertNull(GithubAppUpdater.parseChecksum("not a checksum", "BluePulse-1.3.0.apk"))
    }

    @Test
    fun matchesTheWholeFileName() {
        val sums = "$b  BluePulse-1.3.0.apk.old\n$a *BluePulse-1.3.0.apk\n"
        assertEquals(a, GithubAppUpdater.parseChecksum(sums, "BluePulse-1.3.0.apk"))
    }
}
