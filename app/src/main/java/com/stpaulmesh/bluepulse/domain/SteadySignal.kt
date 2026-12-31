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

/**
 * Signal strengths to sort by. A still device's reading jumps a few dB from packet to packet, so a list sorted by
 * the raw number never sits still. Here a device keeps its place until its signal has moved by [step] dB.
 */
class SteadySignal(private val step: Int = 5) {
    private val held = HashMap<String, Int>()

    /** Takes in the latest readings, by address, and forgets devices that are gone. */
    fun update(latest: Map<String, Int>): Map<String, Int> {
        held.keys.retainAll(latest.keys)
        latest.forEach { (address, rssi) ->
            val before = held[address]
            if (before == null || abs(rssi - before) >= step) held[address] = rssi
        }
        return held.toMap()
    }
}
