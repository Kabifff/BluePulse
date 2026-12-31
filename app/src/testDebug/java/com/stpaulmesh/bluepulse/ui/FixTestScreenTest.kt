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
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.BluePulseApp
import com.stpaulmesh.bluepulse.data.FixTest
import com.stpaulmesh.bluepulse.data.FixTestStore
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.domain.FixReading
import com.stpaulmesh.bluepulse.domain.HeardDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class FixTestScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var test by mutableStateOf(FixTest())
    private var run by mutableStateOf<FixRun?>(null)
    private var scanning by mutableStateOf(true)
    private val clicks = mutableListOf<String>()

    private fun reading(packets: Int, channel: Int = 6, rssi: Double = -60.0) = FixReading(
        System.currentTimeMillis(), List(6) { 10.0 }, (1..6).associate { "D$it" to HeardDevice(List(6) { packets }, rssi) },
        listOf("Your router on 2.4 GHz: channel $channel, 20 MHz wide")
    )

    private fun show() = compose.setContent {
        FixTestScreen(test, run, null, scanning, {}, { clicks += "measure" }, { clicks += "cancel" }, { clicks += "next" }, { clicks += "over" }, {})
    }

    @Test fun walksThroughTheTest() {
        scanning = false
        show()
        compose.onNodeWithText("Measure before").assertIsNotEnabled()
        scanning = true
        compose.onNodeWithText("Measure before").assertIsEnabled().performClick()

        run = FixRun(isAfter = false, seconds = 22.0, counting = true)
        compose.onNodeWithText("38 seconds left").assertIsDisplayed()
        assertTrue(compose.activity.window.decorView.let { v -> v.findKeepScreenOn() })
        run = FixRun(isAfter = false, seconds = 22.0, counting = false)
        compose.onNodeWithText("Paused", substring = true).assertIsDisplayed()

        run = null
        test = FixTest(before = reading(20))
        compose.onNodeWithText("Measure after").performScrollTo().performClick()

        test = test.copy(after = reading(40, channel = 11))
        compose.onNodeWithText("It helped").assertIsDisplayed()
        compose.onNodeWithText("channel 6, 20 MHz wide → channel 11, 20 MHz wide").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Try another fix").performScrollTo().performClick()
        assertEquals(listOf("measure", "measure", "next"), clicks)
    }

    @Test fun aMovedPhoneIsntCalledAFix() {
        test = FixTest(reading(20), reading(40, rssi = -50.0))
        show()
        compose.onNodeWithText("Something moved").assertIsDisplayed()
        compose.onNodeWithText("It helped").assertDoesNotExist()
    }

    @Test fun theFirstMeasurementSurvivesARestart() {
        val context = ApplicationProvider.getApplicationContext<BluePulseApp>()
        val saved = FixTest(reading(20), reading(30))
        FixTestStore(context).save(saved)
        assertEquals(saved, FixTestStore(context).test.value)
        FixTestStore(context).save(FixTest())
        assertEquals(FixTest(), FixTestStore(context).test.value)
    }

    @Test fun cancellingStopsCounting() {
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<BluePulseApp>())
        compose.runOnUiThread { vm.measureFix() }
        compose.waitForIdle()
        assertNotNull(ScanManager.fixProbe)
        assertNotNull(vm.fixRun.value)
        compose.runOnUiThread { vm.cancelFixRun() }
        compose.waitForIdle()
        assertNull(ScanManager.fixProbe)
        assertNull(vm.fixRun.value)
    }

    private fun android.view.View.findKeepScreenOn(): Boolean =
        keepScreenOn || (this is android.view.ViewGroup && (0 until childCount).any { getChildAt(it).findKeepScreenOn() })
}
