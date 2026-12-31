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
import com.stpaulmesh.bluepulse.domain.NoiseHour
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class NoiseHistoryStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val file get() = File(context.filesDir, "noise_history.json")
    private val zone = ZoneId.systemDefault()
    private val start = ZonedDateTime.of(2026, 12, 7, 17, 59, 58, 0, zone)
    private val ms = start.toInstant().toEpochMilli()
    private val day = start.toLocalDate().toEpochDay()

    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!done()) {
            check(System.currentTimeMillis() < end) { "Timed out: $what" }
            Thread.sleep(10)
        }
    }

    @Test fun secondsGoToTheirOwnHourAndSurviveARestart() {
        val store = NoiseHistoryStore(context)
        repeat(4) { store.second(ms + it * 1000, devices = 10 + it) }
        store.second(ms + 3_400, devices = 99) // the list was refreshed: still the same second
        store.drop(ms)
        store.flush(ms + 4_000)
        val expected = listOf(NoiseHour(day, 17, 2, 21, 1), NoiseHour(day, 18, 2, 25))
        assertEquals(expected, store.hours.value)
        waitFor("save") { NoiseHistoryStore(context).hours.value == expected }
    }

    @Test fun hoursFollowThePhonesClock() {
        val store = NoiseHistoryStore(context)
        store.second(ms, 5, ZoneId.of("UTC"))
        store.second(ms + 1000, 5, ZoneId.of("Asia/Tokyo"))
        store.flush(ms + 2000)
        assertEquals(2, store.hours.value.size)
    }

    @Test fun keepsEightWeeks() {
        val store = NoiseHistoryStore(context)
        store.second(ms, 5)
        store.second(ms + 55 * 86_400_000L, 5)
        store.flush(ms + 55 * 86_400_000L)
        assertEquals(2, store.hours.value.size)
        store.second(ms + 57 * 86_400_000L, 5)
        store.flush(ms + 57 * 86_400_000L)
        assertEquals(2, store.hours.value.size)
        assertTrue(store.hours.value.none { it.epochDay == day })
    }

    /** A phone that starts with its clock in 1970 mustn't lose what it had. */
    @Test fun aClockSetBackLosesNothing() {
        val store = NoiseHistoryStore(context)
        store.second(ms, 5)
        store.second(1_000_000, 5)
        store.flush(1_001_000)
        assertTrue(store.hours.value.any { it.epochDay == day })
    }

    @Test fun clearing() {
        val store = NoiseHistoryStore(context)
        store.second(ms, 5)
        store.flush(ms)
        waitFor("save") { file.exists() }
        store.clear()
        assertEquals(emptyList<NoiseHour>(), store.hours.value)
        waitFor("removal") { !file.exists() }
        store.flush()
        assertFalse(file.exists())
    }

    @Test fun aDamagedFileStartsOver() {
        file.writeText("[[1,2")
        assertEquals(emptyList<NoiseHour>(), NoiseHistoryStore(context).hours.value)
    }
}
