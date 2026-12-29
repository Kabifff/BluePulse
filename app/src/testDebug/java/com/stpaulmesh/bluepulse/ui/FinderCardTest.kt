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

import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.data.RssiPoint
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSensor

/** The finder's main card: the vibration switch (against a fake vibrator), a lost signal, and the instructions. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30, 35], qualifiers = "w360dp-h1600dp")
class FinderCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val vibrator: Vibrator
        get() = if (android.os.Build.VERSION.SDK_INT >= 31) {
            compose.activity.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            compose.activity.getSystemService(Vibrator::class.java)
        }

    private var helpSaved = false

    private fun show(ageMs: Long, hasVibrator: Boolean = true, helpSeen: Boolean = true) {
        shadowOf(vibrator).setHasVibrator(hasVibrator)
        shadowOf(compose.activity.getSystemService(SensorManager::class.java))
            .addSensor(ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR))
        val heard = System.currentTimeMillis() - ageMs
        compose.setContent {
            val finder = rememberSignalFinder(
                key = "a", samples = emptyFlow(), initialHistory = { listOf(RssiPoint("a", heard, -60)) },
                initialRssi = -60, playTone = {}, stopTone = {}, heardMs = heard
            )
            Column { FinderCard(finder, FinderHelp(helpSeen) { helpSaved = true }, distance = { null }) }
        }
        compose.mainClock.autoAdvance = false
    }

    private fun flip() {
        compose.onNodeWithText("Vibrate").performClick()
        compose.mainClock.advanceTimeBy(200)
    }

    /** Ms of the last buzz asked for; 0 for none. */
    private fun lastBuzz() = shadowOf(vibrator).milliseconds

    @Test fun offUntilSwitchedOn() {
        show(ageMs = 0)
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(lastBuzz() == 0L)
        flip()
        assertTrue(lastBuzz() > 0)
    }

    @Test fun stopsWhenSwitchedOff() {
        show(ageMs = 0)
        flip()
        flip()
        assertTrue(shadowOf(vibrator).isCancelled)
    }

    @Test fun stopsWhenTheAppIsLeft() {
        show(ageMs = 0)
        flip()
        assertFalse(shadowOf(vibrator).isCancelled)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertTrue(shadowOf(vibrator).isCancelled)
    }

    @Test fun stillWhenTheSignalIsLost() {
        show(ageMs = 60_000)
        flip()
        assertTrue(lastBuzz() == 0L)
    }

    @Test fun lostSignalSaysSoInsteadOfWarmerOrColder() {
        show(ageMs = 60_000)
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Not heard for", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Steady", substring = true).assertDoesNotExist()
    }

    private val instructions get() = compose.onNodeWithText("Hold the phone upright", substring = true)

    @Test fun instructionsShowTheFirstTime() {
        show(ageMs = 0, helpSeen = false)
        instructions.assertIsDisplayed()
        compose.onNodeWithText("Start sweep").performClick()
        compose.mainClock.advanceTimeBy(200)
        assertTrue(helpSaved)
        instructions.assertIsDisplayed() // still there to follow during that first sweep
    }

    @Test fun instructionsStayFoldedAfterThat() {
        show(ageMs = 0)
        instructions.assertDoesNotExist()
        compose.onNodeWithContentDescription("How to sweep").performClick()
        compose.mainClock.advanceTimeBy(200)
        instructions.assertIsDisplayed()
    }

    @Test fun hiddenWithoutAVibrator() {
        show(ageMs = 0, hasVibrator = false)
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Vibrate").assertDoesNotExist()
        compose.onNodeWithText("Beep").assertIsDisplayed()
    }
}
