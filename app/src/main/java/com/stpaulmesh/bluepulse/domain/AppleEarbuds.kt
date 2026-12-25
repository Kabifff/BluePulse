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

/** One reading of a pair of AirPods or Beats, decoded from their Bluetooth advertisement. */
data class EarbudsReading(
    val model: String,
    /** Battery 0-100 in steps of 10, or null when that part isn't reporting (out of range, in a closed case). */
    val left: Int?,
    val right: Int?,
    val case: Int?,
    val leftCharging: Boolean,
    val rightCharging: Boolean,
    val caseCharging: Boolean,
    val leftInEar: Boolean,
    val rightInEar: Boolean,
    val rssi: Int,
    val timeMs: Long
) {
    /** True for over-ear headphones (AirPods Max, Beats Solo…), which report a single battery. */
    val isHeadphones: Boolean get() = model in SINGLE_BATTERY

    val inEarCount: Int get() = (if (leftInEar) 1 else 0) + (if (rightInEar) 1 else 0)

    /** The same reading, ignoring signal and time: for "did anything change?" checks. */
    fun sameValuesAs(o: EarbudsReading?): Boolean = o != null && model == o.model && left == o.left &&
        right == o.right && case == o.case && leftCharging == o.leftCharging && rightCharging == o.rightCharging &&
        caseCharging == o.caseCharging && leftInEar == o.leftInEar && rightInEar == o.rightInEar

    companion object {
        internal val SINGLE_BATTERY = setOf("AirPods Max", "AirPods Max (USB-C)", "Beats Solo3", "Beats Solo Pro", "Beats Studio3", "Beats Studio Pro", "Beats Solo 4")
    }
}

/**
 * Decodes the "proximity pairing" message that AirPods and Beats broadcast a few times a second
 * (Apple manufacturer data, type 0x07). It carries each earbud's battery, the case's battery,
 * which parts are charging, and whether each earbud is in an ear. The layout is not published by
 * Apple; this follows the open-source decoders (OpenPods, CAPod, LibrePods) and the furiousMAC
 * Continuity research.
 */
object AppleEarbuds {
    const val APPLE_COMPANY_ID = 0x004C
    private const val TYPE_PROXIMITY_PAIRING = 0x07
    private const val MIN_LENGTH = 9

    private val models = mapOf(
        0x0220 to "AirPods", 0x0F20 to "AirPods (2nd gen)", 0x1320 to "AirPods (3rd gen)",
        0x1920 to "AirPods 4", 0x1B20 to "AirPods 4 (ANC)",
        0x0E20 to "AirPods Pro", 0x1420 to "AirPods Pro 2", 0x2420 to "AirPods Pro 2 (USB-C)", 0x2720 to "AirPods Pro 3",
        0x0A20 to "AirPods Max", 0x1F20 to "AirPods Max (USB-C)",
        0x0320 to "Powerbeats3", 0x0B20 to "Powerbeats Pro", 0x1D20 to "Powerbeats Pro 2", 0x0520 to "BeatsX",
        0x1020 to "Beats Flex", 0x0620 to "Beats Solo3", 0x0C20 to "Beats Solo Pro", 0x2520 to "Beats Solo 4",
        0x0920 to "Beats Studio3", 0x1720 to "Beats Studio Pro", 0x1120 to "Beats Studio Buds",
        0x1620 to "Beats Studio Buds+", 0x1220 to "Beats Fit Pro", 0x2620 to "Beats Solo Buds"
    )

    /**
     * [data] is Apple's manufacturer-specific data without the company ID, as Android's
     * ScanRecord.getManufacturerSpecificData(0x004C) returns it. Null for anything else.
     */
    fun decode(data: ByteArray?, rssi: Int, timeMs: Long): EarbudsReading? {
        if (data == null || data.size < MIN_LENGTH) return null
        if (u(data[0]) != TYPE_PROXIMITY_PAIRING) return null
        if (u(data[1]) + 2 > data.size || u(data[1]) < MIN_LENGTH - 2) return null
        val modelId = (u(data[3]) shl 8) or u(data[4])
        val status = u(data[5])
        val pods = u(data[6])
        val flags = u(data[7]) shr 4
        val caseLevel = u(data[7]) and 0x0F
        // Bit 0x20: the left earbud is the "primary" one, and the nibbles are in left/right order.
        val leftPrimary = status and 0x20 != 0
        val leftLevel = if (leftPrimary) pods and 0x0F else pods shr 4
        val rightLevel = if (leftPrimary) pods shr 4 else pods and 0x0F
        val primaryInEar = status and 0x02 != 0
        val secondaryInEar = status and 0x08 != 0
        val leftCharging = flags and (if (leftPrimary) 0x01 else 0x02) != 0
        val rightCharging = flags and (if (leftPrimary) 0x02 else 0x01) != 0
        return EarbudsReading(
            model = models[modelId] ?: "AirPods or Beats",
            left = level(leftLevel),
            right = level(rightLevel),
            case = level(caseLevel),
            leftCharging = leftCharging,
            rightCharging = rightCharging,
            caseCharging = flags and 0x04 != 0,
            // A charging earbud is in the case, whatever the ear bits say.
            leftInEar = !leftCharging && (if (leftPrimary) primaryInEar else secondaryInEar),
            rightInEar = !rightCharging && (if (leftPrimary) secondaryInEar else primaryInEar),
            rssi = rssi,
            timeMs = timeMs
        )
    }

    /** Battery nibble: 0-10 means 0-100 %, 15 means "not reporting". */
    private fun level(n: Int): Int? = if (n in 0..10) n * 10 else null

    private fun u(b: Byte) = b.toInt() and 0xFF
}

/**
 * AirPods change their Bluetooth address every few minutes, so the advertisement can't be
 * matched to the pair you've connected. Like other earbud apps, this picks the strongest nearby
 * signal: your own earbuds are normally inches from the phone. Sticks with the same model so a
 * passer-by's AirPods don't take over for a moment.
 */
class EarbudsSelector(private val minRssi: Int = -72, private val staleMs: Long = 6_000, private val switchMarginDb: Int = 10) {
    var current: EarbudsReading? = null
        private set

    /** Returns true when [reading] became the current one. */
    fun offer(reading: EarbudsReading): Boolean {
        if (reading.rssi < minRssi) return false
        val cur = current
        val accept = cur == null ||
            reading.timeMs - cur.timeMs > staleMs ||
            reading.model == cur.model ||
            reading.rssi >= cur.rssi + switchMarginDb
        if (accept) current = reading
        return accept
    }

    fun clear() { current = null }
}

enum class EarAction { NONE, PAUSE, RESUME }

/**
 * Ear detection: pause when an earbud comes out, resume when it goes back in. A change only
 * counts once it has held for [settleMs] (the in-ear bits flicker while you adjust an earbud),
 * and Blue Pulse only resumes playback it paused itself, within [resumeWithinMs].
 */
class EarDetector(private val settleMs: Long = 1_200, private val resumeWithinMs: Long = 10 * 60_000L) {
    private var stableCount = -1
    private var candidate = -1
    private var candidateSince = 0L
    private var pausedAtMs: Long? = null
    private var countBeforePause = 0

    fun update(inEarCount: Int, nowMs: Long, mediaPlaying: Boolean): EarAction {
        if (inEarCount != candidate) {
            candidate = inEarCount
            candidateSince = nowMs
        }
        if (nowMs - candidateSince < settleMs && stableCount >= 0) return EarAction.NONE
        if (stableCount < 0) { // first reading: just learn the state
            stableCount = candidate
            return EarAction.NONE
        }
        if (candidate == stableCount) return EarAction.NONE
        val before = stableCount
        stableCount = candidate
        if (candidate < before && mediaPlaying) {
            pausedAtMs = nowMs
            countBeforePause = before
            return EarAction.PAUSE
        }
        val paused = pausedAtMs
        if (paused != null && candidate >= countBeforePause && nowMs - paused <= resumeWithinMs) {
            pausedAtMs = null
            return EarAction.RESUME
        }
        if (candidate == 0) pausedAtMs = null // both out for good: forget the pause
        return EarAction.NONE
    }

    fun reset() {
        stableCount = -1
        candidate = -1
        pausedAtMs = null
    }
}
