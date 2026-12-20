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

import com.stpaulmesh.bluepulse.hid.HidReports
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UtilityFeaturesTest {

    // ------------------------------------------------------------ HID keyboard / mouse reports

    @Test
    fun keyMapCoversLettersDigitsAndShiftedSymbols() {
        assertEquals(0x04 to false, HidReports.keyFor('a'))
        assertEquals(0x1D to false, HidReports.keyFor('z'))
        assertEquals(0x04 to true, HidReports.keyFor('A'))
        assertEquals(0x1E to false, HidReports.keyFor('1'))
        assertEquals(0x27 to false, HidReports.keyFor('0'))
        assertEquals(0x1E to true, HidReports.keyFor('!'))
        assertEquals(0x1F to true, HidReports.keyFor('@'))
        assertEquals(0x2C to false, HidReports.keyFor(' '))
        assertEquals(HidReports.KEY_ENTER to false, HidReports.keyFor('\n'))
        assertEquals(0x38 to true, HidReports.keyFor('?'))
        assertNull(HidReports.keyFor('é'))
    }

    @Test
    fun reportsHaveTheSizesTheDescriptorDeclares() {
        assertEquals(8, HidReports.keyboardReport(0x04, HidReports.MOD_SHIFT).size)
        assertEquals(HidReports.MOD_SHIFT.toByte(), HidReports.keyboardReport(0x04, HidReports.MOD_SHIFT)[0])
        assertEquals(0x04.toByte(), HidReports.keyboardReport(0x04)[2])
        assertArrayEquals(byteArrayOf(1, 127, -127, 0), HidReports.mouseReport(1, 500, -500))
        assertArrayEquals(byteArrayOf(0xE9.toByte(), 0x00), HidReports.consumerReport(HidReports.VOLUME_UP))
    }

    @Test
    fun descriptorCollectionsAreBalanced() {
        val d = HidReports.DESCRIPTOR.map { it.toInt() and 0xFF }
        // Walk the short items so data bytes aren't mistaken for tags.
        var i = 0
        var open = 0
        while (i < d.size) {
            val tag = d[i]
            val size = when (tag and 0x03) { 3 -> 4; else -> tag and 0x03 }
            if (tag == 0xA1) open++
            if (tag == 0xC0) open--
            i += 1 + size
        }
        assertEquals(d.size, i)
        assertEquals(0, open)
    }

    // ------------------------------------------------------------ connection history

    @Test
    fun summaryTracksLastDropPlaceAndDuration() {
        val a = "AA:BB:CC:DD:EE:FF"
        val newestFirst = listOf(
            ConnectionEvent(a, "Earbuds", false, 10_000_000, 51.5, -0.1),
            ConnectionEvent(a, "Earbuds", true, 7_000_000),
            ConnectionEvent(a, "Earbuds", false, 5_000_000, 40.0, -70.0),
            ConnectionEvent(a, null, true, 2_000_000),
            ConnectionEvent("11:22:33:44:55:66", "Car", true, 9_000_000)
        )
        val summaries = ConnectionHistoryStore.summarize(newestFirst)
        assertEquals(listOf(a, "11:22:33:44:55:66"), summaries.map { it.address })
        val buds = summaries.first()
        assertEquals("Earbuds", buds.name)
        assertFalse(buds.connectedNow)
        assertEquals(2, buds.totalConnections)
        assertEquals(3_000_000L + 3_000_000L, buds.totalConnectedMs)
        assertEquals(51.5, buds.lastDisconnectLat!!, 0.0)
        assertEquals(10_000_000L, buds.lastDisconnectedMs)
        assertTrue(summaries[1].connectedNow)
    }

    // ------------------------------------------------------------ serial terminal buffer

    @Test
    fun timestampsArePrefixedOncePerLine() {
        val buf = SerialTextBuffer(clock = { 0L })
        buf.timestamps = true
        buf.appendIncoming("ab".toByteArray())
        buf.appendIncoming("c\r\nd\n".toByteArray())
        val lines = buf.text.value.split("\n").filter { it.isNotEmpty() }
        assertEquals(2, lines.size)
        assertTrue(lines.all { it.startsWith("[") })
        assertTrue(lines[0].endsWith("abc\r"))
        assertTrue(lines[1].endsWith("d"))
    }

    @Test
    fun hexViewAndLocalEchoGoOnTheirOwnLines() {
        val buf = SerialTextBuffer()
        buf.appendIncoming("par".toByteArray())
        buf.appendLocal("> ping")
        buf.hexView = true
        buf.appendIncoming(byteArrayOf(0x41, 0x0D, 0x0A))
        assertEquals("par\n> ping\n41 0D 0A\n", buf.text.value)
    }

    @Test
    fun scrollBackIsCapped() {
        val buf = SerialTextBuffer(maxChars = 10)
        buf.appendIncoming("0123456789ABCDEF".toByteArray())
        assertEquals("6789ABCDEF", buf.text.value)
    }

    // ------------------------------------------------------------ codec names

    @Test
    fun codecDescriptionDecodesFlags() {
        assertEquals("LDAC • 96 kHz • 24-bit", PairedDeviceManager.describeCodec(4, 0x8, 0x2))
        assertEquals("AAC • 44.1 kHz • 16-bit", PairedDeviceManager.describeCodec(1, 0x1, 0x1))
        assertEquals("SBC", PairedDeviceManager.describeCodec(0, 0, 0))
    }
}
