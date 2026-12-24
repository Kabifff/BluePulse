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
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.TrackerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class TrackerHistoryStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val file get() = File(context.filesDir, "tracker_history.json")

    @Test
    fun historySurvivesARestart() {
        val store = TrackerHistoryStore(context)
        store.record("AA", TrackerType.TILE, 1_000, GeoPoint(44.9, -93.1), flagged = true)
        store.record("BB", TrackerType.AIR_TAG, 2_000, null, flagged = false)
        store.save()
        val again = TrackerHistoryStore(context).history.value
        assertEquals(listOf("BB", "AA"), again.map { it.address })
        assertEquals(listOf(GeoPoint(44.9, -93.1)), again[1].places)
        assertTrue(again[1].flagged)
    }

    @Test
    fun oldestMakeRoomButFollowersStay() {
        val store = TrackerHistoryStore(context, maxEntries = 3)
        store.record("follower", TrackerType.TILE, 1, null, flagged = true)
        for (i in 2..6) store.record("t$i", TrackerType.AIR_TAG, i.toLong(), null, flagged = false)
        assertEquals(listOf("t6", "t5", "follower"), store.history.value.map { it.address })
    }

    @Test
    fun oneUnreadableEntryDoesNotCostTheRest() {
        file.writeText(
            """[{"address":"AA","type":"TILE","first":1,"last":2,"count":3},{"address":"BB"},
               {"address":"CC","type":"TILE","first":1,"last":5,"count":1}]"""
        )
        assertEquals(listOf("CC", "AA"), TrackerHistoryStore(context).history.value.map { it.address })
    }

    @Test
    fun aDamagedFileStartsEmpty() {
        file.writeText("[{\"address\":")
        assertTrue(TrackerHistoryStore(context).history.value.isEmpty())
    }
}
