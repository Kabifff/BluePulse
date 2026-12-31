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

import com.stpaulmesh.bluepulse.decoder.BeaconInfo
import com.stpaulmesh.bluepulse.decoder.SensorReading
import com.stpaulmesh.bluepulse.domain.InterferenceReport
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.domain.TrackerBattery
import com.stpaulmesh.bluepulse.domain.TrackerType

enum class RadioKind(val label: String) { LE("Bluetooth LE"), CLASSIC("Classic Bluetooth") }

/** Latest known state of one Bluetooth device seen by the scanner. */
data class DeviceRecord(
    val address: String,
    val name: String?,
    val rssi: Int,
    val txPower: Int?,
    val estimatedDistanceMeters: Double,
    val rawHex: String,
    val trackerType: TrackerType,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val seenCount: Int,
    val isConnectable: Boolean,
    val isTrusted: Boolean,
    val possibleFollower: Boolean,
    val kind: RadioKind = RadioKind.LE,
    val companyName: String? = null,
    val beacon: BeaconInfo? = null,
    val advIntervalMs: Long? = null,
    val isFavorite: Boolean = false,
    val nickname: String? = null,
    val classicType: String? = null,
    /** Rough battery level, for trackers that broadcast it (Apple Find My items). */
    val battery: TrackerBattery? = null,
    /** Temperature, humidity and the like, for sensors that broadcast them. */
    val sensor: SensorReading? = null,
    /** A Meshtastic radio, whose node list can be read. */
    val isMeshtastic: Boolean = false
) {
    val displayName: String
        get() = nickname?.takeIf { it.isNotBlank() } ?: name?.takeIf { it.isNotBlank() } ?: sensor?.title ?: "Unknown Node"
}

data class RssiPoint(val address: String, val timeMs: Long, val rssi: Int)

data class ScanState(
    val isScanning: Boolean = false,
    val classicScanning: Boolean = false,
    val devices: List<DeviceRecord> = emptyList(),
    val report: InterferenceReport? = null,
    val followerAlerts: List<TrackerAlert> = emptyList(),
    val error: String? = null
)
