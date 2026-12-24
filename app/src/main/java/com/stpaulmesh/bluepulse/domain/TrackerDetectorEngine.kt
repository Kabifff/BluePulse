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
    FIND_HUB("Google Find Hub tracker"),
    /** A cheap generic key finder ("iTag" style) that rings over standard Bluetooth services. */
    KEY_FINDER("Key finder"),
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
    private val placeSeparationM: Double = 400.0,
    private val maxTracked: Int = 2_000
) {
    private class Sighting(var firstSeenMs: Long, var lastSeenMs: Long, var count: Int) {
        val places = mutableListOf<GeoPoint>()
    }

    private val seenTrackers = mutableMapOf<String, Sighting>()

    /**
     * Works out what kind of tracker an advertisement comes from. [serviceData] is keyed by the
     * 16-bit UUID in upper-case hex ("FEAA"), as [com.stpaulmesh.bluepulse.decoder.AdvertisingPacketDecoder] gives it.
     */
    fun inspect(
        name: String?,
        bytes: ByteArray?,
        serviceUuids: List<String>,
        serviceData: Map<String, ByteArray> = emptyMap()
    ): TrackerType {
        val n = name.orEmpty()
        val uuids = serviceUuids.map { it.uppercase() }
        return when {
            n.contains("AirTag", ignoreCase = true) -> TrackerType.AIR_TAG
            n.contains("SmartTag", ignoreCase = true) -> TrackerType.SMART_TAG
            n.contains("Tile", ignoreCase = true) -> TrackerType.TILE
            uuids.any { it.startsWith(SMART_TAG_UUID_PREFIX) } -> TrackerType.SMART_TAG
            uuids.any { it.startsWith(TILE_UUID_PREFIX_1) || it.startsWith(TILE_UUID_PREFIX_2) } -> TrackerType.TILE
            isFindHubFrame(serviceData["FEAA"]) -> TrackerType.FIND_HUB
            bytes != null && bytes.size > 10 && isAppleFindMyPayload(bytes) -> TrackerType.AIR_TAG
            // Any other tracker that follows the cross-industry unwanted-tracker spec (DULT).
            serviceData.containsKey(DULT_SERVICE_DATA) -> TrackerType.UNKNOWN_TRACKER
            isKeyFinder(n, uuids) -> TrackerType.KEY_FINDER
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
                if (seenTrackers.size > maxTracked) forgetOldest()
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

    /**
     * Trackers change address, so the list would grow for as long as the app runs. Drops the least useful
     * tenth: those seen in the fewest places first, then those seen longest ago.
     */
    private fun forgetOldest() {
        seenTrackers.entries
            .sortedWith(compareBy({ it.value.places.size.coerceAtLeast(1) }, { it.value.lastSeenMs }))
            .take((maxTracked / 10).coerceAtLeast(1))
            .forEach { seenTrackers.remove(it.key) }
    }

    @Synchronized
    fun reset() = seenTrackers.clear()

    /**
     * Google's Find Hub network (FMDN) shares the Eddystone service UUID 0xFEAA, with frame type
     * 0x40 (or 0x41 while the tracker is in "unwanted tracking protection" mode) before its
     * ephemeral ID. Eddystone beacons use 0x00 to 0x30, so they don't match.
     */
    private fun isFindHubFrame(data: ByteArray?): Boolean =
        data != null && data.size >= 2 && (data[0] == 0x40.toByte() || data[0] == 0x41.toByte())

    /**
     * Generic key finders ("iTag" and friends) name themselves, or advertise the standard Link Loss
     * service (0x1803) that makes a tag beep when the phone walks away.
     */
    private fun isKeyFinder(name: String, uuids: List<String>): Boolean =
        KEY_FINDER_NAMES.any { name.contains(it, ignoreCase = true) } || uuids.any { it.startsWith(LINK_LOSS_UUID_PREFIX) }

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
        private const val LINK_LOSS_UUID_PREFIX = "00001803"
        private const val DULT_SERVICE_DATA = "FCB2"
        private val KEY_FINDER_NAMES = listOf("iTag", "KeyFinder", "Key Finder", "Key_Finder")

        fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
            return 2 * r * asin(sqrt(h))
        }
    }
}
