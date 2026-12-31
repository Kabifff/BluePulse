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

import kotlin.math.roundToInt

/**
 * A distance as precise as signal strength allows: whole meters close by, then steps of 5 and 10.
 * The unit never wraps onto a line of its own. Null when there's no estimate.
 */
fun roughDistance(meters: Double): String? = when {
    meters < 0 -> null
    meters < 1 -> "under 1\u00A0m"
    meters < 9.5 -> "about ${meters.roundToInt()}\u00A0m"
    meters < 27.5 -> "about ${(meters / 5).roundToInt() * 5}\u00A0m"
    else -> "about ${(meters / 10).roundToInt() * 10}\u00A0m"
}

/** "12s ago", then whole minutes once seconds stop being useful. */
fun shortAgo(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s < 120) "${s}s ago" else "${s / 60}\u00A0min ago"
}

/** What a device probably is, for its icon. */
enum class DeviceCategory(val label: String) {
    TRACKER("Tracker"),
    SENSOR("Sensor"),
    BEACON("Beacon"),
    MESH("Meshtastic node"),
    AUDIO("Audio device"),
    WATCH("Watch"),
    COMPUTER("Computer"),
    PHONE("Phone"),
    OTHER("Bluetooth device");

    companion object {
        private val WATCH_NAMES = Regex("""\b(watch\d*|fitbit|garmin|amazfit|mi band|smart band)\b""", RegexOption.IGNORE_CASE)
        private val AUDIO_NAMES = Regex(
            """buds|airpods|headphone|headset|earphone|speaker|soundbar|\b(jbl|bose|beats|sonos|jabra|soundcore|w[fh]-\w+)\b""",
            RegexOption.IGNORE_CASE
        )
        private val COMPUTER_NAMES = Regex("""\b(desktop|laptop|macbook|imac|thinkpad)\b""", RegexOption.IGNORE_CASE)
        private val PHONE_NAMES = Regex("""\b(iphone|pixel \d+\w*|galaxy [saz]\d+\w*)\b""", RegexOption.IGNORE_CASE)

        /** [name] is the name the device sends, not the user's own: "Watch bag" isn't a watch. */
        fun of(tracker: TrackerType, isBeacon: Boolean, classicType: String?, name: String?, isSensor: Boolean = false, isMesh: Boolean = false): DeviceCategory {
            val n = name.orEmpty()
            return when {
                tracker.isTracker -> TRACKER
                isMesh -> MESH
                isSensor -> SENSOR // before beacons: Govee thermometers send an iBeacon too
                isBeacon -> BEACON
                classicType == "Audio / video" -> AUDIO
                classicType == "Computer" -> COMPUTER
                classicType == "Phone" -> PHONE
                classicType == "Wearable" -> WATCH
                AUDIO_NAMES.containsMatchIn(n) -> AUDIO // before phones and watches: "Pixel Buds"
                WATCH_NAMES.containsMatchIn(n) -> WATCH
                COMPUTER_NAMES.containsMatchIn(n) -> COMPUTER
                PHONE_NAMES.containsMatchIn(n) -> PHONE
                else -> OTHER
            }
        }
    }
}

private val COMPANY_SUFFIX = Regex(
    """[,\s]+(inc|llc|ltd|limited|co|corp|corporation|gmbh|asa|ab|ag|sp\. z o\.o|international|electronics)\.?$""",
    RegexOption.IGNORE_CASE
)

/** "Samsung Electronics Co. Ltd." -> "Samsung": the maker's name without its legal form. */
fun shortMaker(company: String): String {
    var s = company.trim()
    while (true) {
        val next = s.replace(COMPANY_SUFFIX, "").trim()
        if (next == s || next.isEmpty()) return s
        s = next
    }
}

/** Signal strength as 0 to 4 bars. */
fun signalBars(rssi: Int): Int = when {
    rssi >= -60 -> 4
    rssi >= -70 -> 3
    rssi >= -80 -> 2
    rssi >= -90 -> 1
    else -> 0
}
