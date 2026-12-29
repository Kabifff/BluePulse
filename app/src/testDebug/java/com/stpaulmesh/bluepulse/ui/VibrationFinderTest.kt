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

import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

/** The vibration switch in the finder, against a fake vibrator. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30, 35], qualifiers = "w360dp-h1600dp")
class VibrationFinderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val vibrator: Vibrator
        get() = if (android.os.Build.VERSION.SDK_INT >= 31) {
            compose.activity.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            compose.activity.getSystemService(Vibrator::class.java)
        }

    private fun show(ageMs: Long, hasVibrator: Boolean = true) {
        shadowOf(vibrator).setHasVibrator(hasVibrator)
        val heard = System.currentTimeMillis() - ageMs
        compose.setContent {
            val finder = rememberSignalFinder(
                key = "a", samples = emptyFlow(), initialHistory = { listOf(RssiPoint("a", heard, -60)) },
                initialRssi = -60, playTone = {}, stopTone = {}, heardMs = heard
            )
            Column { SignalFinderCards(finder) { "" } }
        }
        compose.mainClock.autoAdvance = false
    }

    private fun flip() {
        compose.onNodeWithText("Vibration finder").performClick()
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

    @Test fun hiddenWithoutAVibrator() {
        show(ageMs = 0, hasVibrator = false)
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Vibration finder").assertDoesNotExist()
        compose.onNodeWithText("Audio finder").assertIsDisplayed()
    }
}
