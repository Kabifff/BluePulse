/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateScheduleTest {
    @Test
    fun updateModeDefaultsToOptInManual() {
        assertEquals(UpdateMode.MANUAL, UpdateMode.fromPref(null))
        assertEquals(UpdateMode.MANUAL, UpdateMode.fromPref("unknown"))
        assertEquals(UpdateMode.MANUAL, UpdateMode.fromPref("manual"))
        assertEquals(UpdateMode.AUTO_CHECK, UpdateMode.fromPref("auto_check"))
        assertEquals(UpdateMode.AUTO_INSTALL, UpdateMode.fromPref("auto_install"))
    }

    @Test
    fun scheduleEvaluationCoversStartupAndSixTwelveTwentyFourHourAndWeeklyIntervals() {
        assertEquals(UpdateInterval.STARTUP_ONLY, UpdateInterval.fromPref("startup_only"))
        assertEquals(UpdateInterval.EVERY_6_HOURS, UpdateInterval.fromPref("6h"))
        assertEquals(UpdateInterval.EVERY_12_HOURS, UpdateInterval.fromPref("12h"))
        assertEquals(UpdateInterval.EVERY_24_HOURS, UpdateInterval.fromPref("24h"))
        assertEquals(UpdateInterval.WEEKLY, UpdateInterval.fromPref("weekly"))
        assertEquals(UpdateInterval.EVERY_24_HOURS, UpdateInterval.fromPref(null))

        val now = 1_800_000_000_000L
        assertFalse(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.MANUAL, true, UpdateInterval.EVERY_6_HOURS, 0L, now, true))
        assertTrue(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_CHECK, true, UpdateInterval.STARTUP_ONLY, now - 1_000L, now, true))
        assertFalse(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_CHECK, true, UpdateInterval.STARTUP_ONLY, 0L, now, false))
        assertFalse(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_INSTALL, false, UpdateInterval.EVERY_6_HOURS, now - 3_600_000L, now, false))
        assertTrue(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_INSTALL, false, UpdateInterval.EVERY_6_HOURS, now - 6L * 3_600_000L, now, false))
        assertFalse(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_CHECK, false, UpdateInterval.EVERY_12_HOURS, now - 11L * 3_600_000L, now, false))
        assertTrue(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_CHECK, false, UpdateInterval.EVERY_12_HOURS, now - 12L * 3_600_000L, now, false))
        assertFalse(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_CHECK, false, UpdateInterval.EVERY_24_HOURS, now - 23L * 3_600_000L, now, false))
        assertTrue(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_CHECK, false, UpdateInterval.EVERY_24_HOURS, now - 24L * 3_600_000L, now, false))
        assertFalse(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_CHECK, false, UpdateInterval.WEEKLY, now - 6L * 86_400_000L, now, false))
        assertTrue(UpdateSchedule.shouldRunScheduledCheck(UpdateMode.AUTO_CHECK, false, UpdateInterval.WEEKLY, now - 7L * 86_400_000L, now, false))
    }
}
