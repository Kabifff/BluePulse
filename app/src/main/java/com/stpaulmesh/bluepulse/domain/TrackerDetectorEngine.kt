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

enum class TrackerType(val label: String) {
    AIR_TAG("Apple Find My tracker"),
    SMART_TAG("Samsung SmartTag"),
    TILE("Tile tracker"),
    UNKNOWN_TRACKER("Unknown tracker"),
    STANDARD_BLE("Standard BLE");

    val isTracker: Boolean get() = this != STANDARD_BLE
}

data class TrackerAlert(
    val deviceAddress: String,
    val type: TrackerType,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val detectionCount: Int,
    val isFollowingUser: Boolean
)

/**
 * Identifies common item trackers and flags any that stay near you for a long time.
 * [followAfterMs] is how long a tracker must keep showing up before it is flagged;
 * a gap longer than [gapResetMs] starts the clock over.
 */
class TrackerDetectorEngine(
    private val followAfterMs: Long = 10 * 60_000L,
    private val gapResetMs: Long = 5 * 60_000L,
    private val minDetections: Int = 20
) {
    private data class Sighting(var firstSeenMs: Long, var lastSeenMs: Long, var count: Int)

    private val seenTrackers = mutableMapOf<String, Sighting>()

    fun inspect(name: String?, bytes: ByteArray?, serviceUuids: List<String>): TrackerType {
        val n = name.orEmpty()
        val uuids = serviceUuids.map { it.uppercase() }
        return when {
            n.contains("AirTag", ignoreCase = true) -> TrackerType.AIR_TAG
            n.contains("SmartTag", ignoreCase = true) -> TrackerType.SMART_TAG
            n.contains("Tile", ignoreCase = true) -> TrackerType.TILE
            uuids.any { it.startsWith(SMART_TAG_UUID_PREFIX) } -> TrackerType.SMART_TAG
            uuids.any { it.startsWith(TILE_UUID_PREFIX_1) || it.startsWith(TILE_UUID_PREFIX_2) } -> TrackerType.TILE
            bytes != null && bytes.size > 10 && isAppleFindMyPayload(bytes) -> TrackerType.AIR_TAG
            else -> TrackerType.STANDARD_BLE
        }
    }

    /** Records one sighting. Returns an alert for trackers, or null for ordinary devices. */
    @Synchronized
    fun recordSighting(address: String, type: TrackerType, nowMs: Long): TrackerAlert? {
        if (!type.isTracker) return null
        val s = seenTrackers[address]
        val sighting = if (s == null || nowMs - s.lastSeenMs > gapResetMs) {
            Sighting(nowMs, nowMs, 1).also { seenTrackers[address] = it }
        } else {
            s.lastSeenMs = nowMs
            s.count += 1
            s
        }
        val following = sighting.lastSeenMs - sighting.firstSeenMs >= followAfterMs &&
            sighting.count >= minDetections
        return TrackerAlert(address, type, sighting.firstSeenMs, sighting.lastSeenMs, sighting.count, following)
    }

    @Synchronized
    fun reset() = seenTrackers.clear()

    private fun isAppleFindMyPayload(bytes: ByteArray): Boolean {
        // Manufacturer data: company 0x004C (Apple, little-endian 4C 00) followed by type 0x12 (Find My)
        for (i in 0 until bytes.size - 2) {
            if (bytes[i] == 0x4C.toByte() && bytes[i + 1] == 0x00.toByte() && bytes[i + 2] == 0x12.toByte()) {
                return true
            }
        }
        return false
    }

    companion object {
        private const val SMART_TAG_UUID_PREFIX = "0000FD5A"
        private const val TILE_UUID_PREFIX_1 = "0000FEED"
        private const val TILE_UUID_PREFIX_2 = "0000FEEC"
    }
}
