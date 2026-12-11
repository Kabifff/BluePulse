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

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class TrackerType(val label: String) {
    AIR_TAG("Apple Find My tracker"),
    SMART_TAG("Samsung SmartTag"),
    TILE("Tile tracker"),
    UNKNOWN_TRACKER("Unknown tracker"),
    STANDARD_BLE("Standard BLE");

    val isTracker: Boolean get() = this != STANDARD_BLE
}

data class GeoPoint(val lat: Double, val lon: Double)

data class TrackerAlert(
    val deviceAddress: String,
    val type: TrackerType,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val detectionCount: Int,
    val isFollowingUser: Boolean,
    /** Separate places (at least [TrackerDetectorEngine] placeSeparationM apart) where it was seen. */
    val distinctPlaces: Int = 0
)

/**
 * Identifies common item trackers and flags any that seem to travel with you: either it keeps
 * showing up for [followAfterMs], or it has been seen at [minPlaces] places far enough apart
 * that it can't just be a neighbour's.
 */
class TrackerDetectorEngine(
    private val followAfterMs: Long = 10 * 60_000L,
    private val gapResetMs: Long = 5 * 60_000L,
    private val minDetections: Int = 20,
    private val minPlaces: Int = 3,
    private val placeSeparationM: Double = 400.0
) {
    private class Sighting(var firstSeenMs: Long, var lastSeenMs: Long, var count: Int) {
        val places = mutableListOf<GeoPoint>()
    }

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
    fun recordSighting(address: String, type: TrackerType, nowMs: Long, where: GeoPoint? = null): TrackerAlert? {
        if (!type.isTracker) return null
        val s = seenTrackers[address]
        val sighting = if (s == null || nowMs - s.lastSeenMs > gapResetMs) {
            Sighting(nowMs, nowMs, 1).also { new ->
                s?.let { new.places.addAll(it.places) } // places survive gaps: that's the point of that rule
                seenTrackers[address] = new
            }
        } else {
            s.lastSeenMs = nowMs
            s.count += 1
            s
        }
        if (where != null && sighting.places.none { distanceMeters(it, where) < placeSeparationM }) {
            sighting.places.add(where)
        }
        val followingByTime = sighting.lastSeenMs - sighting.firstSeenMs >= followAfterMs &&
            sighting.count >= minDetections
        val followingByPlace = sighting.places.size >= minPlaces
        return TrackerAlert(
            address, type, sighting.firstSeenMs, sighting.lastSeenMs, sighting.count,
            followingByTime || followingByPlace, sighting.places.size
        )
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

        fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
            return 2 * r * asin(sqrt(h))
        }
    }
}
