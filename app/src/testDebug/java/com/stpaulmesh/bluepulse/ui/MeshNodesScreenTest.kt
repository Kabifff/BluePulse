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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.decoder.MeshNode
import com.stpaulmesh.bluepulse.domain.MeshNodeList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class MeshNodesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var state by mutableStateOf(MeshState("A", reading = true))
    private var reads = 0

    @Test fun readingThenErrorThenList() {
        compose.setContent { MeshNodesScreen("Node", state, { reads++ }, {}) }
        compose.onNodeWithText("Connecting to the node…").assertIsDisplayed()
        state = state.copy(count = 1)
        compose.onNodeWithText("Reading: 1 node so far").assertIsDisplayed()
        state = MeshState("A", error = "No luck")
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, reads)

        val now = 1_800_000_000_000
        val own = MeshNode(1, "Mine", batteryPercent = 12)
        state = MeshState("A", list = MeshNodeList(own, listOf(MeshNode(2, "Far", hopsAway = 1, lastHeardMs = now - 3 * 3_600_000)), now))
        compose.onNodeWithText("12%, low").assertIsDisplayed()
        compose.onNodeWithText("1 other node").assertIsDisplayed()
        compose.onNodeWithText("Heard 3\u00A0h ago · 1 hop away").assertIsDisplayed()
        compose.onNodeWithContentDescription("Read again").performClick()
        assertEquals(2, reads)
        state = MeshState("A", list = MeshNodeList(own, emptyList(), now))
        compose.onNodeWithText("No other nodes yet").assertIsDisplayed()
    }

    @Test fun wording() {
        val now = 1_800_000_000_000
        assertEquals("time not known", heardAgo(null, now))
        assertEquals("time not known", heardAgo(now + 3_600_000, now))
        assertEquals("just now", heardAgo(now + 60_000, now))
        assertEquals("2\u00A0days ago", heardAgo(now - 2 * 86_400_000L, now))
        assertEquals("direct, signal -7.5\u00A0dB", meshRoute(MeshNode(1, snr = -7.5f, hopsAway = 0)))
        assertEquals("2 hops away", meshRoute(MeshNode(1, snr = -7.5f, hopsAway = 2)))
        assertEquals("over the internet", meshRoute(MeshNode(1, hopsAway = 0, viaInternet = true)))
        val home = MeshNode(1, latitude = 44.95, longitude = -93.1)
        assertEquals("about 1.1\u00A0km from your node", meshDistance(home, MeshNode(2, latitude = 44.96, longitude = -93.1)))
        assertEquals("about 50\u00A0m from your node", meshDistance(home, home))
        assertNull(meshDistance(home, MeshNode(2)))
    }
}
