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

import kotlin.math.abs

/** What the hand-off needs to know about one device heard by the scanner. */
data class HandoffCandidate(
    val address: String,
    val type: TrackerType,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val rssi: Int
)

/**
 * Trackers change their Bluetooth address from time to time so they can't be followed. While the
 * finder is pointing at one, this spots the moment it goes quiet and the same kind of tracker
 * appears under a new address at a similar signal strength, so the finder can carry on with it.
 */
object TrackerHandoff {
    /** How long the target must be silent before we look for its new address. */
    const val SILENCE_MS = 6_000L
    /** The new address must have first appeared no earlier than this before the target went quiet. */
    const val APPEAR_WINDOW_MS = 4_000L
    /** And must be heard recently. */
    const val FRESH_MS = 4_000L
    /** Signal of the new address must be within this many dB of the target's last reading. */
    const val MAX_RSSI_JUMP_DB = 12

    /**
     * Returns the address the target most likely moved to, or null if there's no clear answer
     * (no candidate, or two equally likely ones: better to wait than follow the wrong tracker).
     */
    fun findNewAddress(
        targetAddress: String,
        targetType: TrackerType,
        targetLastHeardMs: Long,
        targetLastRssi: Int,
        devices: List<HandoffCandidate>,
        nowMs: Long
    ): String? {
        if (!targetType.isTracker) return null
        if (nowMs - targetLastHeardMs < SILENCE_MS) return null
        val candidates = devices.filter {
            it.address != targetAddress &&
                it.type == targetType &&
                it.firstSeenMs >= targetLastHeardMs - APPEAR_WINDOW_MS &&
                nowMs - it.lastSeenMs <= FRESH_MS &&
                abs(it.rssi - targetLastRssi) <= MAX_RSSI_JUMP_DB
        }.sortedBy { abs(it.rssi - targetLastRssi) }
        return when {
            candidates.isEmpty() -> null
            candidates.size == 1 -> candidates[0].address
            // Two or more: only pick one if it is clearly the closer match.
            abs(candidates[1].rssi - targetLastRssi) - abs(candidates[0].rssi - targetLastRssi) >= 6 -> candidates[0].address
            else -> null
        }
    }
}
