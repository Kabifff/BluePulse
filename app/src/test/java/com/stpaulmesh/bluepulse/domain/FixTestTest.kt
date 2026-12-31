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
import java.util.Random
import kotlin.math.exp

class FixTestTest {

    // ------------------------------------------------------------ measuring

    /** Sends [perSecond] packets each second and ticks once a second, like the scanner does. */
    private class Clock(val probe: FixProbe, var now: Long) {
        fun seconds(n: Int, valid: Boolean = true, step: Long = 1_000, perSecond: Int = 4) = repeat(n) {
            repeat(perSecond) { probe.record("A", -60) }
            now += step
            probe.tick(now, valid)
        }
    }

    @Test
    fun countsOnlyAfterSettling_andStopsAfterAMinute() {
        val c = Clock(FixProbe(0), 0)
        c.seconds(5)
        assertEquals(0.0, c.probe.measuredSeconds, 0.0)
        assertNull(c.probe.reading(c.now, emptyList()))
        c.seconds(60)
        assertTrue(c.probe.done)
        c.seconds(30) // too late to count
        val r = c.probe.reading(c.now, listOf("x"))!!
        assertEquals(60.0, r.seconds, 0.01)
        assertEquals(240, r.devices.getValue("A").total)
        assertEquals(4.0, r.packetsPerSecond, 0.01)
        assertEquals(-60.0, r.devices.getValue("A").meanRssi, 0.01)
    }

    @Test
    fun pausedTime_andItsPackets_areLeftOut() {
        val c = Clock(FixProbe(0), 0)
        c.seconds(25)
        c.seconds(40, valid = false) // screen off
        assertFalse(c.probe.counting)
        c.seconds(1, step = 20_000) // the app was held up
        assertEquals(20.0, c.probe.measuredSeconds, 0.01)
        c.seconds(40)
        assertEquals(4.0, c.probe.reading(c.now, emptyList())!!.packetsPerSecond, 0.01)
    }

    // ------------------------------------------------------------ comparing

    private val rng = Random(7)

    private fun poisson(mean: Double): Int {
        if (mean > 50) return (mean + rng.nextGaussian() * Math.sqrt(mean)).toInt().coerceAtLeast(0)
        val limit = exp(-mean)
        var k = 0
        var p = rng.nextDouble()
        while (p > limit) { k++; p *= rng.nextDouble() }
        return k
    }

    /**
     * A room of [rates] (packets a second for each device) where [heard] of them get through. Reception wanders by
     * [wander] from block to block, and each device by [own] from one measurement to the next.
     */
    private fun measure(rates: List<Double>, heard: Double = 1.0, wander: Double = 0.05, own: Double = 0.05, rssi: Double = -65.0, name: String = "d"): FixReading {
        val air = List(6) { exp(rng.nextGaussian() * wander) }
        val devices = rates.mapIndexed { i, rate ->
            val mine = exp(rng.nextGaussian() * own)
            "$name$i" to HeardDevice(air.map { poisson(rate * 10 * heard * it * mine) }, rssi)
        }.toMap()
        return FixReading(0, List(6) { 10.0 }, devices)
    }

    private val room = listOf(8.0, 5.0, 3.0, 2.0, 1.0, 1.0, 0.8, 0.5)

    private fun share(n: Int = 1_000, verdict: FixVerdict, run: () -> FixResult) = (1..n).count { run().verdict == verdict } / n.toDouble()

    @Test
    fun noChange_isAlmostNeverCalledOne() {
        for ((rates, wander) in listOf(room to 0.05, room to 0.2, room.take(3) to 0.1, List(30) { 1.5 } to 0.05)) {
            val results = List(1_000) { FixComparison.compare(measure(rates, wander = wander), measure(rates, wander = wander)).verdict }
            val wrong = results.count { it == FixVerdict.BETTER || it == FixVerdict.WORSE } / 1_000.0
            println("${rates.size} devices, wander $wander: false alarms $wrong, same ${results.count { it == FixVerdict.SAME }}")
            assertTrue("False alarms: $wrong", wrong <= 0.05)
        }
    }

    @Test
    fun bigChanges_areFound_andNamedTheRightWayRound() {
        val better = share(verdict = FixVerdict.BETTER) { FixComparison.compare(measure(room, heard = 0.5), measure(room, heard = 0.9)) }
        val worse = share(verdict = FixVerdict.WORSE) { FixComparison.compare(measure(room), measure(room, heard = 0.6)) }
        val few = share(verdict = FixVerdict.BETTER) { FixComparison.compare(measure(room.take(3), heard = 0.4), measure(room.take(3))) }
        println("found: better $better, worse $worse, three devices $few")
        assertTrue("$better", better > 0.95)
        assertTrue("$worse", worse > 0.95)
        assertTrue("$few", few > 0.7)
    }

    @Test
    fun devicesThatArriveOrLeave_dontCount() {
        val before = measure(room, wander = 0.0, own = 0.0)
        val crowd = measure(List(20) { 9.0 }, name = "new")
        val r = FixComparison.compare(before, before.copy(devices = before.devices + crowd.devices))
        assertEquals(FixVerdict.SAME, r.verdict)
        assertEquals(0, r.changePercent)
        assertEquals(20, r.leftOut)
    }

    @Test
    fun oneDeviceThatGoesQuiet_isNotAnInterferenceChange() {
        val before = measure(room, wander = 0.0, own = 0.0)
        val quiet = before.devices + ("d0" to HeardDevice(List(6) { 4 }, -65.0)) // the chattiest one connected to something
        val r = FixComparison.compare(before, before.copy(devices = quiet))
        assertTrue("$r", r.verdict != FixVerdict.WORSE)
    }

    @Test
    fun tooFewSharedDevices_andMovedPhone_areSaid() {
        val before = measure(room)
        assertEquals(FixVerdict.TOO_FEW, FixComparison.compare(before, measure(room, name = "x")).verdict)
        assertFalse(FixComparison.usable(measure(room.take(2))))
        assertTrue(FixComparison.usable(before))
        val r = FixComparison.compare(before, measure(room, heard = 1.6, rssi = -56.0))
        assertEquals(9, r.signalShiftDb)
        assertTrue(r.moved)
    }

    @Test
    fun wifiFacts_nameTheRoutersChannel() {
        val router = WifiAp("11:22:33:44:55:66", "Home", 2437, -45, 40, 2447)
        val report = InterferenceSourceAnalyzer().analyze(
            emptyList(), listOf(router), OwnWifiLink("Home", router.bssid, 2437, -45), emptyList(), 1_000
        )
        assertEquals(
            listOf("This phone's Wi-Fi: 2.4 GHz", "Your router on 2.4 GHz: channel 6, 40 MHz wide", "Wi-Fi networks on 2.4 GHz: 1"),
            wifiFacts(report)
        )
    }
}
