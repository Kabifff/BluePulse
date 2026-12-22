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
import com.stpaulmesh.bluepulse.decoder.hexToBytesOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerExtrasTest {
    private val engine = TrackerDetectorEngine()
    private val decoder = AdvertisingPacketDecoder()

    private fun bytes(hex: String) = hex.hexToBytesOrNull()!!

    private fun type(hex: String, name: String? = null): TrackerType {
        val b = bytes(hex)
        val p = decoder.decode(b)
        return engine.inspect(name ?: p.localName, b, p.allServiceUuids, p.serviceData)
    }

    // ---------------------------------------------------------------- Find Hub and key finders

    @Test
    fun findHubFrameIsAGoogleTracker() {
        // Flags, then service data 0xFEAA (AA FE), frame type 0x40 and a 20-byte ephemeral ID, then hashed flags.
        val adv = "020106" + "1916AAFE40" + "00112233445566778899AABBCCDDEEFF00112233" + "00"
        assertEquals(TrackerType.FIND_HUB, type(adv))
    }

    @Test
    fun findHubInProtectionModeIsStillAGoogleTracker() {
        val adv = "020106" + "1916AAFE41" + "00112233445566778899AABBCCDDEEFF00112233" + "00"
        assertEquals(TrackerType.FIND_HUB, type(adv))
    }

    @Test
    fun eddystoneBeaconIsNotATracker() {
        // Eddystone-URL (frame 0x10) shares the 0xFEAA UUID.
        val adv = "020106" + "0D16AAFE10F803676F6F676C6507"
        assertEquals(TrackerType.STANDARD_BLE, type(adv))
    }

    @Test
    fun dultTrackerOfAnyMakerIsATracker() {
        // Service data 0xFCB2 (B2 FC): the cross-industry unwanted-tracker payload.
        val adv = "020106" + "0716B2FC0200AABB"
        assertEquals(TrackerType.UNKNOWN_TRACKER, type(adv))
    }

    @Test
    fun iTagByNameIsAKeyFinder() {
        assertEquals(TrackerType.KEY_FINDER, engine.inspect("iTAG            ", null, emptyList()))
        assertEquals(TrackerType.KEY_FINDER, engine.inspect("KeyFinder", null, emptyList()))
    }

    @Test
    fun linkLossServiceMakesAKeyFinder() {
        // Complete list of 16-bit UUIDs: 0x1803 (Link Loss) and 0x1802 (Immediate Alert).
        val adv = "020106" + "0503031802" + "18"
        assertEquals(TrackerType.KEY_FINDER, type(adv))
    }

    @Test
    fun ordinaryDeviceStaysOrdinary() {
        val adv = "020106" + "03030F18" + "0809426F7365205143"
        assertEquals(TrackerType.STANDARD_BLE, type(adv))
    }

    // ---------------------------------------------------------------- AirTag battery

    private fun appleNearby(status: Int) = bytes("020106" + "07FF4C001202%02X03".format(status))

    @Test
    fun batteryLevelComesFromTheTopTwoBits() {
        assertEquals(TrackerBattery.FULL, FindMyBattery.decode(appleNearby(0x10)))
        assertEquals(TrackerBattery.MEDIUM, FindMyBattery.decode(appleNearby(0x50)))
        assertEquals(TrackerBattery.LOW, FindMyBattery.decode(appleNearby(0x90)))
        assertEquals(TrackerBattery.CRITICAL, FindMyBattery.decode(appleNearby(0xD4)))
    }

    @Test
    fun separatedBroadcastAlsoCarriesBattery() {
        val key = "11".repeat(22)
        val adv = bytes("1EFF4C001219" + "90" + key + "01" + "A5")
        assertEquals(TrackerBattery.LOW, FindMyBattery.decode(adv))
    }

    @Test
    fun noBatteryForOtherDevices() {
        assertNull(FindMyBattery.decode(null))
        assertNull(FindMyBattery.decode(bytes("020106" + "0AFF4C001005031C112233"))) // Apple "nearby info", not Find My
        assertNull(FindMyBattery.decode(bytes("04FF4C0012"))) // cut short
        assertNull(FindMyBattery.decode(bytes("0916AAAA4C0012019000"))) // 4C 00 12 inside service data, not manufacturer data
    }

    @Test
    fun lowAndVeryLowNeedAttention() {
        assertFalse(TrackerBattery.FULL.isLow)
        assertFalse(TrackerBattery.MEDIUM.isLow)
        assertTrue(TrackerBattery.LOW.isLow)
        assertTrue(TrackerBattery.CRITICAL.isLow)
        assertEquals(TrackerBattery.LOW, TrackerBattery.fromName("LOW"))
        assertNull(TrackerBattery.fromName("nonsense"))
    }

    // ---------------------------------------------------------------- safe places

    @Test
    fun safePlaceCoversItsRadiusOnly() {
        val home = SafePlace("Home", 44.9537, -93.0900, 150)
        val places = listOf(home)
        assertEquals(home, SafePlaces.containing(places, GeoPoint(44.9545, -93.0900))) // ~90 m north
        assertNull(SafePlaces.containing(places, GeoPoint(44.9567, -93.0900))) // ~330 m north
        assertNull(SafePlaces.containing(places, null)) // location unknown: not safe
        assertNull(SafePlaces.containing(emptyList(), GeoPoint(44.9537, -93.0900)))
    }

    // ---------------------------------------------------------------- maker apps

    @Test
    fun makerAppsMatchTheTracker() {
        assertEquals(listOf(MakerApps.TILE, MakerApps.LIFE360), MakerApps.forType(TrackerType.TILE).map { it.packageName })
        assertEquals(listOf(MakerApps.SMARTTHINGS), MakerApps.forType(TrackerType.SMART_TAG).map { it.packageName })
        assertEquals(listOf(MakerApps.FIND_HUB), MakerApps.forType(TrackerType.FIND_HUB).map { it.packageName })
        assertTrue(MakerApps.forType(TrackerType.AIR_TAG).isEmpty())
        assertTrue(MakerApps.forType(TrackerType.KEY_FINDER).isEmpty())
        assertTrue(MakerApps.ALL_PACKAGES.containsAll(TrackerType.entries.flatMap { MakerApps.forType(it) }.map { it.packageName }))
    }

    // ---------------------------------------------------------------- NFC links

    @Test
    fun foundTagMakerComesFromTheLink() {
        assertEquals("Apple AirTag or Find My item", FoundTagLinks.maker("https://found.apple.com/airtag?pid=5500&b=00&pt=004c"))
        assertEquals("Samsung SmartTag", FoundTagLinks.maker("https://smartthingsfind.samsung.com/lost?id=1"))
        assertEquals("example.org", FoundTagLinks.maker("https://example.org/tag"))
        assertEquals("Unknown tag", FoundTagLinks.maker("not a link"))
    }

    @Test
    fun onlyWebLinksAreOpened() {
        assertTrue(FoundTagLinks.isWebLink("https://found.apple.com/airtag?pid=5500"))
        assertTrue(FoundTagLinks.isWebLink("http://example.org/"))
        assertFalse(FoundTagLinks.isWebLink("javascript:alert(1)"))
        assertFalse(FoundTagLinks.isWebLink("intent://scan/#Intent;scheme=zxing;end"))
        assertFalse(FoundTagLinks.isWebLink("file:///sdcard/x"))
        assertFalse(FoundTagLinks.isWebLink("tel:5551234"))
        assertFalse(FoundTagLinks.isWebLink("https://"))
    }
}
