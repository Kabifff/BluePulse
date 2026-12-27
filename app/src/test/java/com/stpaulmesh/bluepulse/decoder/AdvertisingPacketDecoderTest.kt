/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.decoder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AdvertisingPacketDecoderTest {

    private lateinit var decoder: AdvertisingPacketDecoder

    @Before
    fun setUp() {
        decoder = AdvertisingPacketDecoder()
    }

    @Test
    fun decode_validFlagsAndTxPower_parsesCorrectly() {
        val payload = byteArrayOf(
            0x02, 0x01.toByte(), 0x06.toByte(),
            0x02, 0x0A.toByte(), (-10).toByte()
        )

        val result = decoder.decode(payload)

        assertEquals(0x06, result.flags)
        assertEquals(-10, result.txPowerLevel)
    }

    @Test
    fun decode_manufacturerSpecificData_parsesCompanyIdAndPayload() {
        val payload = byteArrayOf(
            0x05, 0xFF.toByte(), 0x4C.toByte(), 0x00.toByte(), 0x12.toByte(), 0x34.toByte()
        )

        val result = decoder.decode(payload)

        assertEquals(0x004C, result.manufacturerId)
        assertEquals("1234", result.manufacturerDataHex)
    }

    @Test
    fun decode_16bitServiceUuidAndLocalName() {
        val name = "Heltec".toByteArray()
        val payload = byteArrayOf(0x03, 0x03, 0xAA.toByte(), 0xFE.toByte()) +
            byteArrayOf((name.size + 1).toByte(), 0x09) + name

        val result = decoder.decode(payload)

        assertEquals(listOf("0000FEAA-0000-1000-8000-00805F9B34FB"), result.serviceUuids)
        assertEquals("Heltec", result.localName)
    }

    @Test
    fun decode_serviceDataUuid_isReported() {
        val payload = byteArrayOf(0x05, 0x16, 0x5A, 0xFD.toByte(), 0x01, 0x02)
        val result = decoder.decode(payload)
        assertTrue(result.allServiceUuids.contains("0000FD5A-0000-1000-8000-00805F9B34FB"))
    }

    @Test
    fun decode_truncatedPacket_doesNotCrash() {
        val result = decoder.decode(byteArrayOf(0x09, 0xFF.toByte(), 0x4C))
        assertNull(result.manufacturerId)
    }

    @Test
    fun hexToBytes_acceptsSpacesAndRejectsBadInput() {
        assertEquals("01A0FF", "01 a0 ff".hexToBytesOrNull()!!.toHex())
        assertNull("0G".hexToBytesOrNull())
        assertNull("ABC".hexToBytesOrNull())
    }

    @Test
    fun hexParsingTakesOnlyHexDigits() {
        org.junit.Assert.assertArrayEquals(byteArrayOf(0x0A, 0xFF.toByte()), "0x0a FF".hexToBytesOrNull())
        assertEquals("0AFF", byteArrayOf(0x0A, 0xFF.toByte()).toHex())
        listOf("", "A", "+1", "-1+2", "0G").forEach { org.junit.Assert.assertNull(it, it.hexToBytesOrNull()) }
    }
}
