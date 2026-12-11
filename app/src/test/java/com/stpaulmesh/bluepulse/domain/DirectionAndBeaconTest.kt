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

import com.stpaulmesh.bluepulse.decoder.AdvertisingPacketDecoder
import com.stpaulmesh.bluepulse.decoder.BeaconInfo
import com.stpaulmesh.bluepulse.decoder.BeaconParser
import com.stpaulmesh.bluepulse.decoder.GattValueDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.random.Random

class DirectionAndBeaconTest {

    /** Simulated body-shadow sweep: signal is strongest facing [target], ~10 dB weaker facing away. */
    private fun sweep(target: Float, noiseDb: Double = 2.0, seed: Int = 1): DirectionFix {
        val est = DirectionEstimator()
        val rnd = Random(seed)
        var heading = 0f
        repeat(300) {
            val rssi = -65 + 5 * cos(Math.toRadians((heading - target).toDouble())) + rnd.nextDouble(-noiseDb, noiseDb)
            est.addSample(heading, rssi.toInt())
            heading = (heading + 3.7f) % 360f
        }
        return est.estimate()!!
    }

    @Test
    fun direction_findsTargetBearing() {
        for (target in listOf(0f, 47f, 135f, 260f, 355f)) {
            val fix = sweep(target)
            assertTrue("target $target got ${fix.bearingDeg}", abs(DirectionEstimator.delta(target, fix.bearingDeg)) <= 20f)
            assertTrue(fix.confidence == DirectionConfidence.HIGH || fix.confidence == DirectionConfidence.MEDIUM)
        }
    }

    @Test
    fun direction_partialSweep_isNotConfident() {
        val est = DirectionEstimator()
        for (h in 0..90 step 5) est.addSample(h.toFloat(), -60)
        assertEquals(DirectionConfidence.NONE, est.estimate()!!.confidence)
    }

    @Test
    fun direction_flatSignal_isLowConfidence() {
        val est = DirectionEstimator()
        for (h in 0 until 360 step 5) est.addSample(h.toFloat(), -70)
        assertEquals(DirectionConfidence.LOW, est.estimate()!!.confidence)
    }

    @Test
    fun delta_wrapsAround() {
        assertEquals(20f, DirectionEstimator.delta(350f, 10f), 0.01f)
        assertEquals(-20f, DirectionEstimator.delta(10f, 350f), 0.01f)
    }

    @Test
    fun trend_detectsApproach() {
        val t = SignalTrend()
        for (i in 0 until 30) t.add(i * 200L, -80 + i / 2)
        assertEquals(Trend.WARMER, t.trend(29 * 200L))
    }

    @Test
    fun advertisingInterval_isMedianGap() {
        val times = listOf(0L, 100, 205, 300, 1300, 1400, 1500)
        assertEquals(100L, estimateAdvertisingIntervalMs(times))
    }

    @Test
    fun trackerSeenAtThreePlaces_isFlagged() {
        val engine = TrackerDetectorEngine()
        engine.recordSighting("t", TrackerType.AIR_TAG, 0, GeoPoint(44.95, -93.10))
        engine.recordSighting("t", TrackerType.AIR_TAG, 60_000, GeoPoint(44.97, -93.10))
        val alert = engine.recordSighting("t", TrackerType.AIR_TAG, 120_000, GeoPoint(44.99, -93.10))!!
        assertEquals(3, alert.distinctPlaces)
        assertTrue(alert.isFollowingUser)
    }

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun iBeacon_isDecoded() {
        val adv = hex("0201061AFF4C000215" + "B1E0B0F020264C509B1E505553450001" + "0007" + "002A" + "C5")
        val b = BeaconParser.parse(AdvertisingPacketDecoder().decode(adv)) as BeaconInfo.IBeacon
        assertEquals("B1E0B0F0-2026-4C50-9B1E-505553450001", b.uuid)
        assertEquals(7, b.major)
        assertEquals(42, b.minor)
        assertEquals(-59, b.measuredPower)
    }

    @Test
    fun eddystoneUrl_roundTrips() {
        val encoded = BeaconParser.encodeUrl("https://stpaulmesh.com")!!
        val frame = byteArrayOf(0x10, -20) + encoded
        val adv = byteArrayOf(0x03, 0x03, 0xAA.toByte(), 0xFE.toByte(), (frame.size + 3).toByte(), 0x16, 0xAA.toByte(), 0xFE.toByte()) + frame
        val b = BeaconParser.parse(AdvertisingPacketDecoder().decode(adv)) as BeaconInfo.EddystoneUrl
        assertEquals("https://stpaulmesh.com", b.url)
        assertEquals(-20, b.txPowerAt0m)
    }

    @Test
    fun eddystoneTlm_isDecoded() {
        val frame = hex("2000" + "0BB8" + "1880" + "00000064" + "00000E10")
        val adv = byteArrayOf((frame.size + 3).toByte(), 0x16, 0xAA.toByte(), 0xFE.toByte()) + frame
        val b = BeaconParser.parse(AdvertisingPacketDecoder().decode(adv)) as BeaconInfo.EddystoneTlm
        assertEquals(3000, b.batteryMillivolts)
        assertEquals(24.5, b.temperatureC!!, 0.01)
        assertEquals(100L, b.advertisementCount)
        assertEquals(360.0, b.uptimeSeconds, 0.01)
    }

    @Test
    fun ordinaryAdvert_isNotABeacon() {
        assertNull(BeaconParser.parse(AdvertisingPacketDecoder().decode(hex("020106"))))
    }

    @Test
    fun heartRate_isDecoded() {
        assertEquals("72 bpm, skin contact", GattValueDecoder.decodeKnown("00002A37-0000-1000-8000-00805F9B34FB", hex("0648")))
    }

    @Test
    fun battery_and_temperature_areDecoded() {
        assertEquals("87%", GattValueDecoder.decodeKnown("00002a19-0000-1000-8000-00805f9b34fb", hex("57")))
        // 36.6 °C = mantissa 366, exponent -1  ->  6E 01 00 FF
        val t = GattValueDecoder.decodeKnown("00002A1C-0000-1000-8000-00805F9B34FB", hex("006E0100FF"))
        assertNotNull(t)
        assertTrue(t!!, t.startsWith("36.60"))
    }
}
