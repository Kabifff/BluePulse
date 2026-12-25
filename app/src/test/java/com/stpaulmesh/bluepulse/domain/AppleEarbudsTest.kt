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

class AppleEarbudsTest {
    /** Proximity-pairing message: type 07, length 0x19, then model, status, batteries, flags… */
    private fun msg(model: Int, status: Int, pods: Int, flagsCase: Int): ByteArray {
        val b = ByteArray(27)
        b[0] = 0x07; b[1] = 0x19; b[2] = 0x01
        b[3] = (model shr 8).toByte(); b[4] = model.toByte()
        b[5] = status.toByte(); b[6] = pods.toByte(); b[7] = flagsCase.toByte()
        return b
    }

    @Test
    fun decodesBatteriesChargingAndEars() {
        // Left is primary (0x20), both in ear (0x02 + 0x08); left 90, right 80; case charging at 50.
        val r = AppleEarbuds.decode(msg(0x0E20, 0x2B, 0x89, 0x45), -50, 0)!!
        assertEquals("AirPods Pro", r.model)
        assertEquals(90, r.left)
        assertEquals(80, r.right)
        assertEquals(50, r.case)
        assertTrue(r.caseCharging)
        assertFalse(r.leftCharging || r.rightCharging)
        assertTrue(r.leftInEar && r.rightInEar)
        assertEquals(2, r.inEarCount)
    }

    @Test
    fun swapsSidesWhenTheRightEarbudIsPrimary() {
        // No 0x20 bit: high nibble is left. Primary (right) in ear, secondary (left) out.
        val r = AppleEarbuds.decode(msg(0x1420, 0x02, 0x37, 0x0F), -50, 0)!!
        assertEquals("AirPods Pro 2", r.model)
        assertEquals(30, r.left)
        assertEquals(70, r.right)
        assertNull(r.case) // 0xF: not reporting
        assertTrue(r.rightInEar)
        assertFalse(r.leftInEar)
    }

    @Test
    fun aChargingEarbudIsNeverInAnEar() {
        // Left primary, flag 0x1 = left charging, ear bits claim both in.
        val r = AppleEarbuds.decode(msg(0x0F20, 0x2A, 0x55, 0x15), -50, 0)!!
        assertTrue(r.leftCharging)
        assertFalse(r.leftInEar)
        assertTrue(r.rightInEar)
    }

    @Test
    fun ignoresOtherAppleMessagesAndShortData() {
        assertNull(AppleEarbuds.decode(byteArrayOf(0x12, 0x19, 0x10), -50, 0)) // Find My
        assertNull(AppleEarbuds.decode(byteArrayOf(0x07, 0x19, 0x01, 0x0E), -50, 0))
        assertNull(AppleEarbuds.decode(null, -50, 0))
        assertEquals("AirPods or Beats", AppleEarbuds.decode(msg(0x7720, 0x20, 0x55, 0x05), -50, 0)!!.model)
    }

    @Test
    fun headphonesReportOneBattery() {
        assertTrue(AppleEarbuds.decode(msg(0x0A20, 0x20, 0xF8, 0x0F), -50, 0)!!.isHeadphones)
    }

    @Test
    fun selectorKeepsYourPairAndIgnoresFarOnes() {
        val sel = EarbudsSelector()
        val mine = AppleEarbuds.decode(msg(0x0E20, 0x2B, 0x89, 0x45), -45, 0)!!
        val passerBy = AppleEarbuds.decode(msg(0x0F20, 0x2B, 0x33, 0x45), -50, 1_000)!!
        val far = AppleEarbuds.decode(msg(0x0F20, 0x2B, 0x33, 0x45), -85, 2_000)!!
        assertTrue(sel.offer(mine))
        assertFalse(sel.offer(passerBy)) // other model, not 10 dB stronger
        assertFalse(sel.offer(far))
        assertEquals("AirPods Pro", sel.current!!.model)
        // After yours go quiet, another pair can take over.
        assertTrue(sel.offer(passerBy.copy(timeMs = 10_000)))
    }

    @Test
    fun earDetectionPausesAndResumesOnlyWhatItPaused() {
        val d = EarDetector(settleMs = 1_000)
        assertEquals(EarAction.NONE, d.update(2, 0, mediaPlaying = true)) // learns
        assertEquals(EarAction.NONE, d.update(1, 100, true)) // not settled yet
        assertEquals(EarAction.PAUSE, d.update(1, 1_200, true))
        assertEquals(EarAction.NONE, d.update(2, 2_000, false))
        assertEquals(EarAction.RESUME, d.update(2, 3_100, false))
        // Out while nothing plays: no pause, so no resume either.
        assertEquals(EarAction.NONE, d.update(1, 4_000, false))
        assertEquals(EarAction.NONE, d.update(1, 5_100, false))
        assertEquals(EarAction.NONE, d.update(2, 6_000, false))
        assertEquals(EarAction.NONE, d.update(2, 7_100, false))
    }

    @Test
    fun earDetectionIgnoresFlicker() {
        val d = EarDetector(settleMs = 1_000)
        d.update(2, 0, true)
        assertEquals(EarAction.NONE, d.update(1, 100, true))
        assertEquals(EarAction.NONE, d.update(2, 500, true)) // back before it settled
        assertEquals(EarAction.NONE, d.update(2, 2_000, true))
    }
}
