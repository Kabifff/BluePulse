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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.data.BackupData
import com.stpaulmesh.bluepulse.data.Favorite
import com.stpaulmesh.bluepulse.data.ReadBackup
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The backup card in Settings: a file that was opened is only restored after a yes. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30, 35], qualifiers = "w360dp-h1600dp")
class BackupCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val taps = mutableListOf<String>()

    private fun show(pending: ReadBackup?) = compose.setContent {
        BackupCard(
            busy = false, pending = pending,
            onSave = { taps += "save" }, onOpen = { taps += "open" },
            onRestore = { taps += "restore" }, onCancel = { taps += "cancel" }
        )
    }

    @Test fun buttonsOpenThePickers() {
        show(null)
        compose.onNodeWithText("Restore this backup?").assertDoesNotExist()
        compose.onNodeWithText("Save backup…").performClick()
        compose.onNodeWithText("Restore…").performClick()
        assertEquals(listOf("save", "open"), taps)
    }

    @Test fun showsWhatIsInTheFileBeforeRestoring() {
        val data = BackupData(
            settings = mapOf("dynamic_color" to true),
            favorites = mapOf("a" to Favorite("Keys", owned = true), "b" to Favorite("Bike"))
        )
        show(ReadBackup(data, createdMs = 1_000, skipped = 1))
        compose.onNodeWithText("Settings, 2 favorites (1 marked as yours)").assertIsDisplayed()
        compose.onNodeWithText("1 entry couldn't be read and will be left out.").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Restore").performClick()
        assertEquals(listOf("cancel", "restore"), taps)
    }
}
