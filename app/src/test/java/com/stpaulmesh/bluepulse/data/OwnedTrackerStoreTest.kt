/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class OwnedTrackerStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun claimedTrackerSurvivesARestart() {
        SettingsStore(context).claimTracker("F2:11:8C:3D:7E:90", "  Wallet ", "TILE")
        val fav = SettingsStore(context).favorite("F2:11:8C:3D:7E:90")
        assertNotNull(fav)
        assertEquals("Wallet", fav!!.nickname)
        assertTrue(fav.owned)
        assertEquals("TILE", fav.trackerType)
    }

    @Test
    fun unclaimKeepsTheFavoriteAndItsName() {
        val store = SettingsStore(context)
        store.claimTracker("AA:BB:CC:DD:EE:01", "Keys", "TILE")
        store.unclaimTracker("AA:BB:CC:DD:EE:01")
        val fav = SettingsStore(context).favorite("AA:BB:CC:DD:EE:01")!!
        assertFalse(fav.owned)
        assertEquals("Keys", fav.nickname)
    }

    @Test
    fun blankNameKeepsTheOldOne() {
        val store = SettingsStore(context)
        store.rename("AA:BB:CC:DD:EE:02", "Backpack")
        store.claimTracker("AA:BB:CC:DD:EE:02", " ", "TILE")
        assertEquals("Backpack", store.favorite("AA:BB:CC:DD:EE:02")!!.nickname)
    }
}
