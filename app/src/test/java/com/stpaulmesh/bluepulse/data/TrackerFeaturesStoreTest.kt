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
import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.domain.SafePlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class TrackerFeaturesStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun safePlacesSurviveARestart() {
        val home = SafePlace("Home", 44.95, -93.09, 300)
        SettingsStore(context).addSafePlace(home)
        assertEquals(listOf(home), SettingsStore(context).safePlaces.value)
        SettingsStore(context).removeSafePlace(home)
        assertTrue(SettingsStore(context).safePlaces.value.isEmpty())
    }

    @Test
    fun batteryAndWatchAreSavedWithTheTracker() {
        val store = SettingsStore(context)
        store.claimTracker("AA:BB:CC:00:00:01", "Keys", "KEY_FINDER")
        store.setWatch("AA:BB:CC:00:00:01", true)
        store.setFavoriteBattery("AA:BB:CC:00:00:01", "LOW")
        val fav = SettingsStore(context).favorite("AA:BB:CC:00:00:01")!!
        assertTrue(fav.watch)
        assertEquals("LOW", fav.battery)
    }

    @Test
    fun unclaimingStopsWatching() {
        val store = SettingsStore(context)
        store.claimTracker("AA:BB:CC:00:00:02", "Bag", "KEY_FINDER")
        store.setWatch("AA:BB:CC:00:00:02", true)
        store.unclaimTracker("AA:BB:CC:00:00:02")
        assertFalse(SettingsStore(context).favorite("AA:BB:CC:00:00:02")!!.watch)
    }

    @Test
    fun foundTagsAreKeptNewestFirstWithoutRepeats() {
        val store = FoundTagStore(context)
        val url = "https://found.apple.com/airtag?pid=5500&pi=ABC"
        assertTrue(store.add(FoundTag(url, 1_000_000L, 44.95, -93.09)))
        assertFalse(store.add(FoundTag(url, 1_020_000L))) // same tap, still on the tag
        assertTrue(store.add(FoundTag("https://found.apple.com/airtag?pid=5500&pi=XYZ", 1_030_000L)))
        store.setNote(1_000_000L, "  H0LXY12AB3CD ")
        val saved = FoundTagStore(context).tags.value
        assertEquals(2, saved.size)
        assertEquals(1_030_000L, saved.first().timeMs)
        assertEquals("H0LXY12AB3CD", saved.last().note)
        assertEquals(44.95, saved.last().lat!!, 1e-9)
        FoundTagStore(context).remove(1_030_000L)
        assertEquals(1, FoundTagStore(context).tags.value.size)
    }
}
