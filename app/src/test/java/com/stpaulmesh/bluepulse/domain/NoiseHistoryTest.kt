/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class NoiseHistoryTest {
    private val monday = LocalDate.of(2026, 12, 7).toEpochDay()
    private fun slot(day: Int, hour: Int, devices: Int, seconds: Int = 600, drops: Int = 0) =
        NoiseHour(monday + day, hour, seconds, devices.toLong() * seconds, drops)

    @Test fun nothingMeasured() {
        val s = NoiseStats.summarize(emptyList())
        assertTrue(s.isEmpty)
        assertNull(s.busiest)
        assertEquals(24, s.hours.size)
    }

    @Test fun rankingWaitsForEnoughHoursOnEnoughDays() {
        val twoHours = (0..1).flatMap { listOf(slot(it, 8, 5), slot(it, 18, 20)) }
        assertNull(NoiseStats.summarize(twoHours).busiest)
        // A third hour, but only one day of it.
        assertNull(NoiseStats.summarize(twoHours + slot(0, 12, 50)).busiest)
        val s = NoiseStats.summarize(twoHours + slot(0, 12, 9) + slot(1, 12, 11))
        assertEquals(HourOfDay(18, 20.0, 2), s.busiest)
        assertEquals(8, s.quietest!!.hour)
        assertTrue(s.hoursDiffer)
    }

    /** Ten minutes one day and an hour the next count the same. Moments don't count at all. */
    @Test fun everyDayWeighsTheSame() {
        val s = NoiseStats.summarize(listOf(slot(0, 9, 10, 600), slot(1, 9, 20, 3600), slot(2, 9, 90, 30)))
        assertEquals(HourOfDay(9, 15.0, 2), s.hours[9])
        assertEquals(4230L, s.listenedSeconds)
    }

    @Test fun smallDifferencesAreNotCalled() {
        val s = NoiseStats.summarize((0..2).flatMap { listOf(slot(it, 8, 20), slot(it, 12, 21), slot(it, 18, 23)) })
        assertEquals(18, s.busiest!!.hour)
        assertFalse(s.hoursDiffer)
    }

    @Test fun busiestDay() {
        val twoWeeks = (0..13).flatMap { d -> listOf(8, 12, 18).map { h -> slot(d, h, if (d % 7 == 4) 20 else 10) } }
        val day = NoiseStats.summarize(twoWeeks).busiestDay!!
        assertEquals(DayOfWeek.FRIDAY, day.day)
        assertEquals(20 - 80.0 / 7, day.extra, 0.01)
        assertNull("under a week", NoiseStats.summarize(twoWeeks.take(18)).busiestDay)
        assertNull("all alike", NoiseStats.summarize(twoWeeks.map { it.copy(deviceSeconds = 6000) }).busiestDay)
    }

    /** Mondays measured only at rush hour aren't busy days: rush hour is as busy on the others. */
    @Test fun aDayIsNotBusyBecauseOfTheHourItWasMeasured() {
        val busyHours = listOf(16, 17, 18)
        val slots = (0..13).flatMap { d ->
            if (d % 7 == 0) busyHours.map { slot(d, it, 30) } else busyHours.map { slot(d, it, 30) } + (0..6).map { slot(d, it, 3) }
        }
        assertNull(NoiseStats.summarize(slots).busiestDay)
    }

    @Test fun dropsNameAnHourOnlyWhenThereAreEnough() {
        assertNull(NoiseStats.summarize(listOf(slot(0, 18, 9, drops = 2))).dropHour)
        val s = NoiseStats.summarize(listOf(slot(0, 18, 9, drops = 3), slot(0, 12, 9, seconds = 36_00, drops = 4)))
        assertEquals(18, s.dropHour) // three in ten minutes is more often than four in an hour
        assertEquals(7, s.drops)
    }

    @Test fun eachDropCountsOnce() {
        val c = DropCounter()
        val a = ReceptionBurst(10_000, 20_000, 80, ongoing = false)
        assertEquals(emptyList<Long>(), c.newDrops(listOf(a.copy(ongoing = true))))
        assertEquals(listOf(10_000L), c.newDrops(listOf(a)))
        assertEquals(emptyList<Long>(), c.newDrops(listOf(a)))
        assertEquals("its tail, as the start scrolls away", emptyList<Long>(), c.newDrops(listOf(a.copy(startMs = 15_000))))
        assertEquals(listOf(40_000L), c.newDrops(listOf(a, ReceptionBurst(40_000, 50_000, 70, false))))
    }
}
