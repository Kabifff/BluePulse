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

/**
 * When the finder should read a device's signal over a direct connection instead of waiting for
 * its advertisements. A Tile that's connected to its owner's phone (through the Tile app) often
 * stops advertising, so the scanner goes quiet even though the Tile is right there. Reading the
 * signal over the link keeps the arrow and the warmer/colder meter working.
 *
 * Only for devices you've saved (favorites, and trackers you marked as yours), so the finder
 * never connects to a stranger's device on its own.
 */
object DirectLinkPolicy {
    /** How long without an advertisement before the finder tries a direct connection. */
    const val SILENCE_MS = 4_000L

    fun shouldConnect(isSaved: Boolean, connectedToPhone: Boolean, silentForMs: Long, isScanning: Boolean): Boolean {
        if (!isSaved) return false
        if (connectedToPhone) return true // already linked: it may never advertise again
        return isScanning && silentForMs >= SILENCE_MS
    }

    /**
     * Picks the most likely "your tracker" out of several nearby: the one that's clearly the
     * strongest, when you hold your tracker against the phone. Null when no tracker is close
     * enough ([closeRssi]) or two are too similar to tell apart ([marginDb]).
     */
    fun closest(rssiByAddress: Map<String, Int>, closeRssi: Int = -55, marginDb: Int = 8): String? {
        val sorted = rssiByAddress.entries.sortedByDescending { it.value }
        val best = sorted.firstOrNull() ?: return null
        if (best.value < closeRssi) return null
        val second = sorted.getOrNull(1)
        if (second != null && best.value - second.value < marginDb) return null
        return best.key
    }
}
