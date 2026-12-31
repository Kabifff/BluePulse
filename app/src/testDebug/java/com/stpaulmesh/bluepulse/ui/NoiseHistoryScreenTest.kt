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

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.domain.NoiseHour
import com.stpaulmesh.bluepulse.domain.NoiseStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class NoiseHistoryScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val monday = LocalDate.of(2026, 12, 7).toEpochDay()
    private var hours by mutableStateOf(emptyList<NoiseHour>())

    private fun slot(day: Int, hour: Int, devices: Int) = NoiseHour(monday + day, hour, 600, devices * 600L)
    private fun show() = compose.setContent { NoiseHistoryScreen(hours, true, {}, { hours = emptyList() }, {}) }

    @Test fun fromNothingToAnAnswerAndBack() {
        show()
        compose.onNodeWithText("Nothing measured yet").assertIsDisplayed()
        compose.onNodeWithText("Clear history").assertDoesNotExist()

        hours = listOf(slot(0, 8, 5))
        compose.onNodeWithText("Still learning").assertIsDisplayed()
        compose.onNodeWithText("8\u00A0AM: about 5 devices, measured on 1 day").assertIsDisplayed()

        hours = (0..1).flatMap { listOf(slot(it, 8, 5), slot(it, 12, 9), slot(it, 18, 21)) }
        compose.onNodeWithText("Busiest around 6\u00A0PM, quietest around 8\u00A0AM").assertIsDisplayed()
        compose.onNodeWithContentDescription("Devices by hour. 8\u00A0AM: 5, 12\u00A0PM: 9, 6\u00A0PM: 21").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Clear history").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(6, hours.size)
        compose.onNodeWithText("Clear history").performScrollTo().performClick()
        compose.onNodeWithText("Clear").performClick()
        compose.onNodeWithText("Nothing measured yet").assertIsDisplayed()
    }

    @Test fun wording() {
        assertEquals("18:00", hourLabel(18, true, Locale.US))
        assertEquals("12\u00A0AM", hourLabel(0, false, Locale.US))
        assertEquals("1 minute", listeningTime(61))
        assertEquals("119 minutes", listeningTime(7199))
        assertEquals("2 hours", listeningTime(7200))
        assertEquals("1 device", deviceCount(1.2))
        assertNull(noiseHeadline(NoiseStats.summarize(emptyList())) { "$it" })
        val flat = (0..1).flatMap { listOf(slot(it, 8, 5), slot(it, 12, 5), slot(it, 18, 5)) }
        assertEquals("About as busy at every hour measured", noiseHeadline(NoiseStats.summarize(flat)) { "$it" })
    }
}
