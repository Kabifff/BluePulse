/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.tile

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class TileToaTest {
    /** Hands out 1, 2, 3…: client ID 01 02 03 04, then randA 05…12. */
    private class CountingRandom : SecureRandom() {
        private var next = 1
        override fun nextBytes(bytes: ByteArray) {
            for (i in bytes.indices) bytes[i] = (next++).toByte()
        }
    }

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun rawHmac(key: ByteArray, data: ByteArray) =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    @Test
    fun hmacPadsShortInputToThirtyTwoBytes() {
        val key = ByteArray(16) { it.toByte() }
        assertArrayEquals(rawHmac(key, byteArrayOf(1, 2) + ByteArray(30)), TileToa.hmac(key, byteArrayOf(1), byteArrayOf(2)))
    }

    @Test
    fun hmacCutsLongInputAtThirtyTwoBytes() {
        val key = ByteArray(16) { 7 }
        val parts = ByteArray(20) { 1 } to ByteArray(20) { 2 }
        assertArrayEquals(rawHmac(key, (parts.first + parts.second).copyOf(32)), TileToa.hmac(key, parts.first, parts.second))
    }

    @Test
    fun connectionlessPacketsCarryTheClientId() {
        val toa = TileToa(CountingRandom())
        assertArrayEquals(byteArrayOf(0, 1, 2, 3, 4, 19, 1), toa.connectionless(TileToa.CMD_TDI, byteArrayOf(1)))
        assertArrayEquals(hex("00010203041405060708090a0b0c0d0e0f101112"), toa.connectionless(TileToa.CMD_AUTHENTICATE, toa.randA))
    }

    @Test(expected = IllegalArgumentException::class)
    fun onlyFourKindsGoOutBeforeTheChannelOpens() {
        TileToa(CountingRandom()).connectionless(TileToa.CMD_SONG)
    }

    @Test
    fun channelPacketsMatchReferenceValues() {
        // Worked out separately in Python from the same description of the protocol.
        val toa = TileToa(CountingRandom())
        toa.openChannel(byteArrayOf(0x42) + ByteArray(10) { (0x50 + it).toByte() }, ByteArray(16) { (0x30 + it).toByte() })
        assertEquals(0x42, toa.channelPrefix)
        assertArrayEquals(hex("4212136ca22b11"), toa.inChannel(TileToa.CMD_READY, byteArrayOf(19)))
        assertArrayEquals(hex("4205020103148b70ffaa"), toa.inChannel(TileToa.CMD_SONG, byteArrayOf(2, 1, 3, 20)))
    }

    @Test
    fun parsesConnectionlessAnswers() {
        val toa = TileToa(CountingRandom())
        val forUs = toa.parse(hex("0001020304" + "15" + "aabbcc"))!!
        assertEquals(TileToa.Kind.CONNECTIONLESS, forUs.kind)
        assertEquals(TileToa.RSP_AUTHENTICATE, forUs.prefix)
        assertArrayEquals(hex("aabbcc"), forUs.clean) // no MIC to strip yet
        val toAll = toa.parse(hex("00ffffffff" + "14" + "0105"))!!
        assertEquals(TileToa.RSP_TDI, toAll.prefix)
        assertNull(toa.parse(hex("0009090909" + "15" + "aa"))) // another app's
        assertNull(toa.parse(hex("000102")))
        assertNull(toa.parse(ByteArray(0)))
    }

    @Test
    fun parsesChannelAnswersAndStripsTheMic() {
        val toa = TileToa(CountingRandom())
        assertNull(toa.parse(hex("42" + "01" + "13" + "deadbeef"))) // no channel yet
        toa.openChannel(byteArrayOf(0x42) + ByteArray(10), ByteArray(16))
        val ready = toa.parse(hex("42" + "01" + "1307" + "deadbeef"))!!
        assertEquals(TileToa.Kind.CHANNEL, ready.kind)
        assertEquals(TileToa.RSP_READY, ready.prefix)
        assertArrayEquals(hex("1307"), ready.clean)
        assertNull(toa.parse(hex("43" + "01" + "13" + "deadbeef"))) // another app's channel
    }

    @Test
    fun readyGivesFeaturesWithTheCounterTakenOut() {
        val toa = TileToa(CountingRandom())
        // max payload 19, features 0x3C 0x34 0x21, Tile counter (4 bytes), more features 0x00 0x02
        toa.onReady(hex("13" + "3c3421" + "01000000" + "0002"))
        assertEquals(19, toa.maxPayloadSize)
        assertTrue(toa.supports(TileToa.Feature.TDT)) // byte 0 bit 2
        assertTrue(toa.supports(TileToa.Feature.PPM)) // byte 0 bit 4
        assertFalse(toa.supports(TileToa.Feature.TOFU))
        assertTrue(toa.supports(TileToa.Feature.TCU)) // byte 1 bit 4
        assertTrue(toa.supports(TileToa.Feature.TIME)) // byte 1 bit 5
        assertTrue(toa.supports(TileToa.Feature.TFC)) // byte 2 bit 0
        assertTrue(toa.supports(TileToa.Feature.TRM)) // byte 2 bit 5
        // Feature byte 3 is read one place further on, as the Tile app does.
        assertTrue(toa.supports(TileToa.Feature.TSD))
    }

    @Test
    fun shortReadyHasNoCounter() {
        val toa = TileToa(CountingRandom())
        toa.onReady(hex("13" + "04"))
        assertTrue(toa.supports(TileToa.Feature.TDT))
        assertFalse(toa.supports(TileToa.Feature.TCU))
        assertFalse(toa.supports(TileToa.Feature.TSD))
    }

    @Test
    fun timeAndConnectionSettings() {
        assertArrayEquals(hex("03" + "0000000000000000"), TileToa.timePayload(TileToa.TILE_EPOCH_S * 1000))
        assertArrayEquals(byteArrayOf(3, 0x10, 0, 0, 0, 0, 0, 0, 0), TileToa.timePayload((TileToa.TILE_EPOCH_S + 16) * 1000 + 999))
        assertArrayEquals(hex("2001300104005802"), TileToa.TCU_LOW_DUTY)
        assertArrayEquals(hex("0100000000000000"), TileToa.le64(1))
    }
}
