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

class AnalyzerAndTrackerTest {

    private val analyzer = AdvancedInterferenceAnalyzer()

    @Test
    fun emptySpectrum_isLow() {
        val r = analyzer.analyze(emptyList())
        assertEquals(InterferenceLevel.LOW, r.level)
        assertEquals(0, r.deviceCount)
    }

    @Test
    fun manyDevices_isSevere() {
        val samples = (1..25).map { RssiSample("AA:BB:CC:DD:EE:%02X".format(it), -70) }
        assertEquals(InterferenceLevel.SEVERE, analyzer.analyze(samples).level)
    }

    @Test
    fun fourStrongDevices_isHigh() {
        val samples = (1..4).map { RssiSample("dev$it", -40) }
        assertEquals(InterferenceLevel.HIGH, analyzer.analyze(samples).level)
    }

    @Test
    fun distance_atMeasuredPower_isAboutOneMeter() {
        val d = analyzer.calculateDistance(-59)
        assertTrue("was $d", d in 0.9..1.1)
    }

    @Test
    fun distance_ignoresPositiveTxPower() {
        // Advertised Tx power is positive; it must not produce absurd distances.
        val d = analyzer.calculateDistance(-70, 4)
        assertTrue("was $d", d in 1.0..10.0)
    }

    @Test
    fun appleFindMyPayload_isDetected() {
        val engine = TrackerDetectorEngine()
        val bytes = byteArrayOf(0x1E, 0xFF.toByte(), 0x4C, 0x00, 0x12, 0x19, 0x10, 0x00, 0x00, 0x00, 0x00, 0x00)
        assertEquals(TrackerType.AIR_TAG, engine.inspect(null, bytes, emptyList()))
    }

    @Test
    fun smartTagUuid_isDetected() {
        val engine = TrackerDetectorEngine()
        assertEquals(
            TrackerType.SMART_TAG,
            engine.inspect(null, null, listOf("0000FD5A-0000-1000-8000-00805F9B34FB"))
        )
    }

    @Test
    fun trackerFollowing_flagsAfterThreshold() {
        val engine = TrackerDetectorEngine(followAfterMs = 60_000, gapResetMs = 30_000, minDetections = 5)
        var alert: TrackerAlert? = null
        for (i in 0..10) alert = engine.recordSighting("t1", TrackerType.TILE, i * 10_000L)
        assertTrue(alert!!.isFollowingUser)
    }

    @Test
    fun trackerGap_resetsClock() {
        val engine = TrackerDetectorEngine(followAfterMs = 60_000, gapResetMs = 30_000, minDetections = 2)
        engine.recordSighting("t1", TrackerType.TILE, 0)
        val alert = engine.recordSighting("t1", TrackerType.TILE, 100_000)
        assertFalse(alert!!.isFollowingUser)
        assertEquals(1, alert.detectionCount)
    }

    @Test
    fun ordinaryDevice_noAlert() {
        val engine = TrackerDetectorEngine()
        assertNull(engine.recordSighting("x", TrackerType.STANDARD_BLE, 0))
    }

    @Test
    fun trackerListStaysBoundedAndKeepsWhatWasSeenInSeveralPlaces() {
        val engine = TrackerDetectorEngine(maxTracked = 100)
        engine.recordSighting("follower", TrackerType.TILE, 0, GeoPoint(44.90, -93.10))
        engine.recordSighting("follower", TrackerType.TILE, 1, GeoPoint(44.95, -93.10))
        for (i in 1..5_000) engine.recordSighting("passer-by $i", TrackerType.AIR_TAG, 1L + i)
        val alert = engine.recordSighting("follower", TrackerType.TILE, 6_000, GeoPoint(45.00, -93.10))
        assertTrue(alert!!.isFollowingUser)
    }
}
