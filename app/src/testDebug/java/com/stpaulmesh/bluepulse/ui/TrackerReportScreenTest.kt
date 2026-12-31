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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.data.TrackerHistoryEntry
import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.export.ReportBlock
import com.stpaulmesh.bluepulse.export.ReportChoice
import com.stpaulmesh.bluepulse.export.ReportPdf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class TrackerReportScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var shared: ReportChoice? = null

    private fun show() = compose.setContent {
        TrackerReportScreen(
            address = "T3",
            history = (1..7).map { TrackerHistoryEntry("T$it", TrackerType.TILE, 1, it * 1_000L, 1, emptyList(), flagged = it == 2) },
            foundTags = listOf(FoundTag("https://example.com", 5, note = "SERIAL1")),
            hasSafePlaces = true,
            makeReport = { _, _ -> ReportPdf.of(listOf(ReportBlock.Title("x")), "f") },
            onSave = { _, _, _ -> }, onShare = { c, _ -> shared = c }, onNoPicker = {}, onBack = {}
        )
    }

    private fun tap(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))
        compose.onNodeWithText(text, substring = true).performClick()
    }

    @Test fun sharesExactlyWhatWasPicked() {
        show()
        tap("T2 •") // the flagged one is near the top
        tap("SERIAL1")
        tap("Leave out the position")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Your notes (optional)"))
        compose.onNodeWithText("Your notes (optional)").performTextInput("In my bag")
        compose.onNodeWithText("Share PDF").performClick()
        val c = shared!!
        assertEquals(setOf("T3", "T2"), c.addresses)
        assertEquals(setOf(5L), c.foundTags)
        assertEquals("In my bag", c.notes)
        assertFalse(c.hideSafePlaces)
    }

    @Test fun nothingPicked_nothingToShare() {
        show()
        compose.onNodeWithText("Share PDF").assertIsEnabled()
        tap("T3 •")
        compose.onNodeWithText("Share PDF").assertIsNotEnabled()
        compose.onNodeWithText("Save PDF").assertIsNotEnabled()
    }

    @Test fun olderTrackersAreOneTapAway() {
        show()
        compose.onNodeWithText("T1 •", substring = true).assertDoesNotExist()
        tap("Show all 7")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("T1 •", substring = true))
        compose.onNodeWithText("T1 •", substring = true).assertIsDisplayed()
    }
}
