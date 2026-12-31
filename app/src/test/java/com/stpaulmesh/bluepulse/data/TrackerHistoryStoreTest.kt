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

    // ------------------------------------------------------------ visits, for the report

    private val min = 60_000L
    private val home = GeoPoint(44.9466, -93.1094)
    private val work = GeoPoint(44.9537, -93.0900)

    @Test
    fun stayingMakesOneVisit_gapsAndMovesStartNewOnes() {
        val store = TrackerHistoryStore(context)
        fun hear(atMin: Long, where: GeoPoint?, rssi: Int, age: Long = 0) =
            store.record("AA", TrackerType.TILE, atMin * min, where, false, rssi, accuracyM = 20, fixAgeMs = age)
        hear(0, home, -70, age = 9 * min)
        hear(10, home, -50, age = 1 * min)
        hear(20, home, -60, age = 5 * min)
        hear(25, work, -65) // moved
        hear(60, work, -66) // a gap
        hear(61, null, -67) // position lost
        store.save()
        val v = TrackerHistoryStore(context).history.value.single().visits
        assertEquals(
            listOf(
                TrackerVisit(0, 20 * min, 3, -50, home, 20, 1 * min),
                TrackerVisit(25 * min, 25 * min, 1, -65, work, 20),
                TrackerVisit(60 * min, 60 * min, 1, -66, work, 20),
                TrackerVisit(61 * min, 61 * min, 1, -67)
            ),
            v
        )
    }

    @Test
    fun visitsStayBounded_followersKeepTheirsLongest() {
        val store = TrackerHistoryStore(context, maxVisits = 40)
        for (i in 1L..25) store.record("follower", TrackerType.TILE, i * 20 * min, null, flagged = true)
        for (i in 1L..35) store.record("other", TrackerType.TILE, (600 + i * 20) * min, null, flagged = false)
        for (i in 1L..5) store.record("new", TrackerType.TILE, (2000 + i * 20) * min, null, flagged = false)
        assertEquals(mapOf("new" to 5, "other" to 10, "follower" to 25), store.history.value.associate { it.address to it.visits.size })
        assertEquals(35, store.history.value.first { it.address == "other" }.timesSeen)
    }

    @Test
    fun restoringTwiceDoesntDoubleTheVisits() {
        val store = TrackerHistoryStore(context)
        store.record("AA", TrackerType.TILE, 0, home, false, -60)
        val backup = store.history.value
        store.record("AA", TrackerType.TILE, 5 * min, home, false, -50)
        store.restore(backup)
        store.restore(backup)
        val v = store.history.value.single().visits.single()
        assertEquals(5 * min, v.lastMs)
        assertEquals(2, v.count)
    }
}
