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

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ChartWordsTest {
    @Test fun signal() {
        assertEquals("Signal graph: nothing heard in the last 60 seconds", signalInWords(emptyList(), 60))
        assertEquals("Signal graph, last 60 seconds: now -50 dBm, between -80 and -50, getting stronger", signalInWords(listOf(-80, -70, -60, -50), 60))
        assertTrue(signalInWords(listOf(-50, -60, -70), 60).endsWith("getting weaker"))
        assertTrue(signalInWords(listOf(-60, -62, -61, -60), 60).endsWith("steady"))
        assertTrue(signalInWords(listOf(-60), 60).endsWith("-60"))
    }

    @Test fun numbers() {
        assertEquals(listOf("0", "1012", "23.5", "0.042", "-5.0"), listOf(0f, 1012f, 23.5f, 0.042f, -5f).map(::axisNumber))
    }

    @Test fun times() {
        val now = 1_798_743_600_000
        val day = 86_400_000L
        fun labels(from: Long, end: String? = null) = timeColumns(ApplicationProvider.getApplicationContext(), from, now, end).map { it.second }
        assertEquals("the same hour a day apart is shown once", 2, labels(now - day).size)
        assertEquals("now", labels(now - 7 * day, "now").last())
        assertTrue(labels(now - 7 * day).none { ":" in it })
        assertTrue(labels(now - day, "now").first().contains(":"))
        assertTrue("a minute has no middle worth showing", labels(now - 60_000).size <= 2)
    }
}
