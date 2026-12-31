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
import com.stpaulmesh.bluepulse.decoder.MeshFrame
import com.stpaulmesh.bluepulse.decoder.MeshNode
import com.stpaulmesh.bluepulse.decoder.Meshtastic
import com.stpaulmesh.bluepulse.decoder.hexToBytesOrNull
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MeshNodeReaderTest {
    private fun hex(s: String) = s.replace(" ", "").hexToBytesOrNull()!!
    private fun node(hex: String) = (Meshtastic.parse(hex(hex)) as MeshFrame.Node).node

    // Made by the official Python protobuf library from Meshtastic's own .proto files.
    private val OWN = "080922870108D487CB8D0A124D0A09216131623263336434120C426173652053746174696F6E1A04424153452206313233343536282B38" +
        "0242206B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B1A120D60D3CA1A15401182C818FA012501000000" +
        "2D804D2B6B32150857159A9981401D00004841250000A03F28C09A0C5001"
    private val OTHER = "080922310842121F0A09213030303030303432120B48696C6C746F7020E29BB01A03E29BB02809250000E8C02D70262B6B38014802"
    private val POWERED = "080922190843120D1207476174657761791A0247573202086540014800"
    private val ODD_NAME = "0809221C08441218121320206576696C20E280AE67706A2E0A657865201A0178"
    private val MESSAGE = "0803121A0D4200000015D4C3B2A122090801120568656C6C6F3505000000"
    private val COMPLETE = "38AD9E04"
    private val MY_INFO = "1A0A08D487CB8D0A58F8EB01"
    private val REQUEST = "18AD9E04"

    /** A node as the firmware behaves: silent until asked, then the list, then whatever waits for the phone app. */
    private class FakeNode(private val answers: List<ByteArray>, private val slowStart: Int = 0) : MeshLink {
        var asked: ByteArray? = null
        var reads = 0
        private var next = 0
        override suspend fun write(bytes: ByteArray) { asked = bytes }
        override suspend fun read(): ByteArray {
            reads++
            if (asked == null || reads <= slowStart) return ByteArray(0)
            return answers.getOrNull(next++) ?: ByteArray(0)
        }
        val left get() = answers.size - next
    }

    @Test fun readsEveryField() {
        assertEquals(
            MeshNode(
                num = 0xA1B2C3D4, longName = "Base Station", shortName = "BASE", hardware = "HELTEC V3", role = "Router",
                batteryPercent = 87, voltage = 4.05f, channelUse = 12.5f, airTime = 1.25f, uptimeSeconds = 200_000,
                lastHeardMs = 1_798_000_000_000, latitude = 44.95, longitude = -93.1
            ),
            node(OWN)
        )
        val n = node(OTHER)
        assertEquals("!00000042", n.id)
        assertEquals(-7.25f, n.snr)
        assertEquals(2, n.hopsAway)
        assertEquals("Client", n.role)
        assertTrue(node(POWERED).poweredExternally)
        assertNull(node(POWERED).batteryPercent)
        assertTrue(node(POWERED).viaInternet)
        assertEquals(0, node(POWERED).hopsAway)
        assertEquals(MeshFrame.Complete(69421), Meshtastic.parse(hex(COMPLETE)))
        assertEquals(MeshFrame.MyNumber(0xA1B2C3D4), Meshtastic.parse(hex(MY_INFO)))
        assertEquals(MeshFrame.Traffic, Meshtastic.parse(hex(MESSAGE)))
        assertArrayEquals(hex(REQUEST), Meshtastic.requestNodes())
    }

    /** The point of it all: the user's waiting messages must still be there for the Meshtastic app. */
    @Test fun stopsBeforeTheWaitingMessages() = runBlocking {
        val fake = FakeNode(listOf(OWN, OTHER, POWERED, COMPLETE, MESSAGE, MESSAGE).map(::hex), slowStart = 3)
        var count = 0
        val list = MeshNodeReader.read(fake, { 5L }) { count = it }
        assertEquals("both messages left", 2, fake.left)
        assertEquals("Base Station", list.own!!.longName)
        assertEquals(2, list.others.size)
        assertEquals(3, count)
        assertEquals(5L, list.readMs)
    }

    @Test fun olderFirmwareSendsMoreThanAsked() = runBlocking {
        val fake = FakeNode(listOf(MY_INFO, OTHER, OWN, OTHER, COMPLETE).map(::hex))
        val list = MeshNodeReader.read(fake)
        assertEquals("known by number, not by place", 0xA1B2C3D4, list.own!!.num)
        assertEquals(1, list.others.size)
    }

    @Test fun backsOffWhenAnotherAppIsReading() {
        val fake = FakeNode(listOf(OWN, MESSAGE, MESSAGE, COMPLETE).map(::hex))
        val e = assertThrows(MeshException::class.java) { runBlocking { MeshNodeReader.read(fake) } }
        assertEquals(MeshNodeReader.IN_USE, e.message)
        assertEquals("stopped at the first", 2, fake.left)
        val other = Meshtastic.requestNodes(1234).also { it[0] = (7 shl 3).toByte() } // the end of someone else's list
        assertThrows(MeshException::class.java) { runBlocking { MeshNodeReader.read(FakeNode(listOf(hex(OWN), other, hex(MESSAGE)))) } }
    }

    @Test fun aSilentNodeGivesUp() {
        assertThrows(MeshException::class.java) { runBlocking { MeshNodeReader.read(FakeNode(emptyList())) } }
    }

    @Test fun damagedBytesNeverCrash() {
        val good = listOf(OWN, OTHER, POWERED, MESSAGE).map(::hex)
        good.forEach { b -> for (n in 1 until b.size) Meshtastic.parse(b.copyOf(n)) }
        val random = Random(7)
        repeat(40_000) { Meshtastic.parse(random.nextBytes(random.nextInt(80))) }
        repeat(40_000) {
            val b = good[it % good.size].copyOf()
            b[random.nextInt(b.size)] = random.nextInt().toByte()
            Meshtastic.parse(b)
        }
        assertNull(Meshtastic.parse(hex("22 7F 08")))
    }

    @Test fun namesAreMadeSafe() {
        assertEquals("evil gpj.exe", node(ODD_NAME).longName)
        assertEquals("Meshtastic 0042", MeshNode(0x42).displayName)
    }

    @Test fun sorting() {
        val a = MeshNode(1, longName = "beta", lastHeardMs = 10, hopsAway = 3)
        val b = MeshNode(2, longName = "Alpha", lastHeardMs = 5, hopsAway = 0)
        val c = MeshNode(3, longName = "gamma", lastHeardMs = 20, hopsAway = 0, viaInternet = true)
        val all = listOf(a, b, c)
        assertEquals(listOf(c, a, b), all.sortedFor(MeshSort.HEARD))
        assertEquals("internet last", listOf(b, a, c), all.sortedFor(MeshSort.HOPS))
        assertEquals(listOf(b, a, c), all.sortedFor(MeshSort.NAME))
    }

    @Test fun knownByItsService() {
        val decoder = AdvertisingPacketDecoder()
        assertTrue(Meshtastic.isMeshtastic(decoder.decode(hex("020106 1107 FDEA73E2CA5DA89F1F46A81518B2A16B"))))
        assertFalse(Meshtastic.isMeshtastic(decoder.decode(hex("020106 03030F18"))))
    }
}
