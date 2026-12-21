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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterferenceSourcesTest {

    private val analyzer = InterferenceSourceAnalyzer()
    private val t0 = 1_700_000_000_000L

    private fun ap(bssid: String, ssid: String, ch: Int, rssi: Int, width: Int = 20, util: Int? = null, center: Int? = null) =
        WifiAp(bssid, ssid, WifiBand.frequencyOf24(ch), rssi, width, center ?: WifiBand.frequencyOf24(ch), util)

    /** [seconds] of steady reception: [pps] packets a second from devices 1..[devices]. */
    private fun steady(startSec: Long, seconds: Int, pps: Int, devices: Int = 10, rssi: Int = -65) =
        (0 until seconds).map { ReceptionSecond(startSec + it, pps, pps.toLong() * rssi, (1..devices).toSet()) }

    // ------------------------------------------------------------ Wi-Fi

    @Test
    fun nothingAround_isLowWithNoSources() {
        val r = analyzer.analyze(emptyList(), emptyList(), null, emptyList(), t0)
        assertEquals(InterferenceLevel.LOW, r.level)
        assertTrue(r.sources.isEmpty())
        assertNull(r.bestChannel)
    }

    @Test
    fun strongWideBusyRouter_isHighImpact() {
        val router = ap("aa:aa:aa:aa:aa:01", "Neighbors", 6, -42, width = 40, util = 60, center = 2447)
        assertEquals(Impact.HIGH, Impact.of(analyzer.wifiScore(router)))
        val r = analyzer.analyze(emptyList(), listOf(router), null, emptyList(), t0)
        val s = r.sources.single()
        assertEquals(SourceKind.WIFI, s.kind)
        assertEquals(FindTarget.Wifi(router.bssid), s.find)
        assertTrue(s.detail, s.detail.contains("40 MHz wide"))
        assertTrue(s.fixes.any { it.contains("20 MHz") })
    }

    @Test
    fun faintNeighbor_isLeftOut_andFiveGhzIsIgnored() {
        val faint = ap("aa:aa:aa:aa:aa:02", "Far away", 1, -88)
        val fiveGhz = WifiAp("aa:aa:aa:aa:aa:03", "Fast", 5180, -35, 80)
        assertEquals(0, analyzer.wifiScore(fiveGhz))
        val r = analyzer.analyze(emptyList(), listOf(faint, fiveGhz), null, emptyList(), t0)
        assertTrue(r.sources.isEmpty())
        assertEquals(1, r.wifi24.size)
    }

    @Test
    fun bestChannel_avoidsBusyNeighbors() {
        val wifi = listOf(ap("n1", "A", 1, -50), ap("n2", "B", 6, -55), ap("n3", "C", 6, -60), ap("n4", "D", 11, -82))
        val r = analyzer.analyze(emptyList(), wifi, null, emptyList(), t0)
        assertEquals(11, r.bestChannel)
    }

    @Test
    fun ownTwoPointFourLink_isTopSource_andPointsToFiveGhzSibling() {
        val home = ap("11:22:33:44:55:66", "Fergusons", 6, -45, width = 40, center = 2447)
        val home5 = WifiAp("11:22:33:44:55:67", "Fergusons-5G", 5745, -52, 80)
        val neighbor1 = ap("aa:bb:cc:dd:ee:ff", "Neighbor", 1, -60)
        val neighbor6 = ap("aa:bb:cc:dd:ee:fe", "Other neighbor", 6, -70)
        val own = OwnWifiLink("Fergusons", "11:22:33:44:55:66", 2437, -45)
        val r = analyzer.analyze(emptyList(), listOf(home, home5, neighbor1, neighbor6), own, emptyList(), t0)
        val top = r.sources.first()
        assertEquals(SourceKind.OWN_WIFI, top.kind)
        assertTrue(top.fixes.first(), top.fixes.first().contains("Fergusons-5G"))
        assertTrue(FixAction.OPEN_WIFI_SETTINGS in top.actions)
        // The router itself isn't listed twice, and its 5 GHz side is recognized as yours.
        assertEquals(1, r.sources.count { it.id.contains("11:22:33:44:55:66") || it.kind == SourceKind.OWN_WIFI })
        assertTrue("11:22:33:44:55:67" in r.ownBssids)
        // Neighbors sit on 1 and 6, so 11 is the quietest place for the home router.
        assertEquals(11, r.bestChannel)
        assertTrue(top.fixes.any { it.contains("channel to 11") })
    }

    @Test
    fun ownFiveGhzLink_marksRoutersOtherBandAsYours() {
        val home24 = ap("11:22:33:44:55:66", "Fergusons", 11, -44)
        val own = OwnWifiLink("Fergusons_5G", "11:22:33:44:55:67", 5745, -50)
        val r = analyzer.analyze(emptyList(), listOf(home24), own, emptyList(), t0)
        assertFalse(r.sources.any { it.kind == SourceKind.OWN_WIFI })
        val s = r.sources.single()
        assertTrue(s.title, s.title.startsWith("Your router"))
        assertEquals(listOf(FixAction.OPEN_ROUTER_PAGE), s.actions)
    }

    @Test
    fun bssLoad_isDecoded() {
        val load = WifiBand.parseBssLoad(byteArrayOf(0x0C, 0x00, 0x80.toByte(), 0x00, 0x10))
        assertEquals(BssLoad(12, 50), load)
        assertNull(WifiBand.parseBssLoad(byteArrayOf(1, 2)))
    }

    @Test
    fun channelNumbers() {
        assertEquals(1, WifiBand.channelOf(2412))
        assertEquals(6, WifiBand.channelOf(2437))
        assertEquals(14, WifiBand.channelOf(2484))
        assertEquals(36, WifiBand.channelOf(5180))
        assertEquals(2462, WifiBand.frequencyOf24(11))
    }

    // ------------------------------------------------------------ Bluetooth

    @Test
    fun chattyCloseDevice_isListed_butNeverHighOnItsOwn() {
        val loud = BleEmitter("C4:7B:21:9E:04:5A", "Beacon", -38, 20)
        val quiet = BleEmitter("D8:3A:7C:55:19:E1", "Tag", -85, 2000)
        assertTrue(analyzer.bleScore(loud) <= 45)
        val r = analyzer.analyze(listOf(loud, quiet), emptyList(), null, emptyList(), t0)
        val s = r.sources.single()
        assertEquals("ble:C4:7B:21:9E:04:5A", s.id)
        assertEquals(FindTarget.Bluetooth(loud.address), s.find)
        assertTrue(s.detail, s.detail.contains("50 packets a second"))
        assertTrue(s.fixes.any { it.contains("500–1000 ms") })
    }

    @Test
    fun crowd_appearsWithManyDevices() {
        val crowd = (1..14).map { BleEmitter("AA:BB:CC:DD:EE:%02X".format(it), "Dev $it", -80, 100) }
        val r = analyzer.analyze(crowd, emptyList(), null, emptyList(), t0)
        val s = r.sources.first { it.kind == SourceKind.CROWD }
        assertEquals("14 Bluetooth devices nearby", s.title)
        assertNull(s.find)
    }

    // ------------------------------------------------------------ bursts

    @Test
    fun burst_isFound_whenDevicesComeBack() {
        val start = t0 / 1000
        val history = steady(start, 120, 30) +
            steady(start + 120, 8, 5, devices = 3) +
            steady(start + 128, 30, 30)
        val now = (start + 158) * 1000
        val bursts = BurstDetector.detect(history, now)
        assertEquals(1, bursts.size)
        val b = bursts.single()
        assertEquals(8, b.durationSec)
        assertTrue("loss ${b.lossPercent}", b.lossPercent in 80..85)
        assertFalse(b.ongoing)

        val r = analyzer.analyze(emptyList(), emptyList(), null, history, now)
        val s = r.sources.single { it.kind == SourceKind.BURSTS }
        assertEquals(FindTarget.Reception, s.find)
    }

    @Test
    fun noBurst_whenDevicesLeave() {
        val start = t0 / 1000
        val history = steady(start, 120, 30) +
            steady(start + 120, 8, 5, devices = 3) +
            (0 until 30).map { ReceptionSecond(start + 128 + it, 30, 30L * -65, (50..60).toSet()) }
        assertTrue(BurstDetector.detect(history, (start + 158) * 1000).isEmpty())
    }

    @Test
    fun noBurst_whenPhoneWasCarriedAway() {
        val start = t0 / 1000
        val history = steady(start, 120, 30, rssi = -60) +
            steady(start + 120, 8, 5, devices = 3, rssi = -88) +
            steady(start + 128, 30, 30, rssi = -60)
        assertTrue(BurstDetector.detect(history, (start + 158) * 1000).isEmpty())
    }

    @Test
    fun shortDip_isIgnored() {
        val start = t0 / 1000
        val history = steady(start, 120, 30) + steady(start + 120, 2, 2) + steady(start + 122, 30, 30)
        assertTrue(BurstDetector.detect(history, (start + 152) * 1000).isEmpty())
    }

    @Test
    fun ongoingBurst_isFlagged_andReceptionNowIsLow() {
        val start = t0 / 1000
        val history = steady(start, 120, 30) + steady(start + 120, 6, 6, devices = 4)
        val now = (start + 126) * 1000
        val b = BurstDetector.detect(history, now).single()
        assertTrue(b.ongoing)
        val reception = BurstDetector.current(history, now)
        assertNotNull(reception)
        assertEquals(20, reception!!.percentOfNormal)
        val r = analyzer.analyze(emptyList(), emptyList(), null, history, now)
        assertEquals("Interference happening right now", r.sources.first().title)
    }

    @Test
    fun invalidSeconds_areIgnored() {
        val start = t0 / 1000
        val history = steady(start, 120, 30) +
            (0 until 20).map { ReceptionSecond(start + 120 + it, 0, 0, emptySet(), valid = false) } +
            steady(start + 140, 30, 30)
        assertTrue(BurstDetector.detect(history, (start + 170) * 1000).isEmpty())
    }

    @Test
    fun meter_keepsSecondsInvalid_untilATickSaysOtherwise() {
        val meter = ReceptionMeter()
        meter.tick(t0, valid = false) // e.g. the screen just came back on
        meter.record("A", -60, t0 + 1_000)
        meter.record("A", -60, t0 + 2_000) // closes the previous second without a tick
        assertFalse(meter.history().last().valid)
        meter.tick(t0 + 2_500, valid = true)
        meter.record("A", -60, t0 + 3_000)
        assertTrue(meter.history().last().valid)
    }

    @Test
    fun meter_fillsSilentSeconds() {
        val meter = ReceptionMeter()
        meter.record("A", -60, t0)
        meter.record("B", -70, t0 + 100)
        meter.tick(t0 + 3_100, valid = true)
        val h = meter.history()
        assertEquals(3, h.size)
        assertEquals(2, h[0].packets)
        assertEquals(2, h[0].devices.size)
        assertEquals(0, h[1].packets)
        assertEquals(0, h[2].packets)
    }
}
