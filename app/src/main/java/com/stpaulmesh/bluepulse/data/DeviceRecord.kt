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

import com.stpaulmesh.bluepulse.domain.InterferenceReport
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.domain.TrackerType

/** Latest known state of one Bluetooth LE device seen by the scanner. */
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
    val possibleFollower: Boolean
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: "Unknown Node"
}

data class ScanState(
    val isScanning: Boolean = false,
    val devices: List<DeviceRecord> = emptyList(),
    val report: InterferenceReport? = null,
    val followerAlerts: List<TrackerAlert> = emptyList(),
    val error: String? = null
)
