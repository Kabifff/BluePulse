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

import java.net.URI

/** The rough battery level an Apple Find My item reports in its broadcast. */
enum class TrackerBattery(val label: String, val isLow: Boolean) {
    FULL("Full", false),
    MEDIUM("Medium", false),
    LOW("Low", true),
    CRITICAL("Very low", true);

    companion object {
        fun fromName(name: String?): TrackerBattery? = entries.firstOrNull { it.name == name }
    }
}

object FindMyBattery {
    /**
     * Reads the battery level from an Apple Find My advertisement: manufacturer data
     * (AD type 0xFF) for Apple (4C 00), type 0x12, a length byte, then a status byte whose top
     * two bits are the level (0 full, 1 medium, 2 low, 3 very low). Both the short "near its
     * owner" broadcast and the long "separated" one carry it. It's only four steps, so it's rough.
     */
    fun decode(bytes: ByteArray?): TrackerBattery? {
        if (bytes == null) return null
        for (i in 1 until bytes.size - 4) {
            if (bytes[i - 1] == 0xFF.toByte() && bytes[i] == 0x4C.toByte() && bytes[i + 1] == 0x00.toByte() &&
                bytes[i + 2] == 0x12.toByte()
            ) {
                if (bytes[i + 3].toInt() and 0xFF < 1) return null // no status byte
                val status = bytes[i + 4].toInt() and 0xFF
                return TrackerBattery.entries[(status shr 6) and 0x03]
            }
        }
        return null
    }
}

/**
 * A place where "did you leave it behind?" stays quiet, like home or work: within [radiusM]
 * meters of [lat], [lon].
 */
data class SafePlace(val name: String, val lat: Double, val lon: Double, val radiusM: Int = DEFAULT_RADIUS_M) {
    companion object {
        const val DEFAULT_RADIUS_M = 150
        val RADIUS_CHOICES = listOf(100, 150, 300, 500)
    }
}

object SafePlaces {
    /** The safe place [where] is in, or null (also when the phone's location isn't known). */
    fun containing(places: List<SafePlace>, where: GeoPoint?): SafePlace? {
        if (where == null) return null
        return places.firstOrNull { TrackerDetectorEngine.distanceMeters(GeoPoint(it.lat, it.lon), where) <= it.radiusM }
    }
}

/** A tracker maker's own app, which can ring or locate your tracker with your account. */
data class MakerApp(val label: String, val packageName: String)

object MakerApps {
    const val TILE = "com.thetileapp.tile"
    const val LIFE360 = "com.life360.android.safetymapd"
    const val SMARTTHINGS = "com.samsung.android.oneconnect"
    const val FIND_HUB = "com.google.android.apps.adm"

    val ALL_PACKAGES = listOf(TILE, LIFE360, SMARTTHINGS, FIND_HUB)

    /**
     * Apps that can find a [type] tracker. Apple has no Find My app for Android, and generic key
     * finders don't need one: Blue Pulse rings them itself.
     */
    fun forType(type: TrackerType): List<MakerApp> = when (type) {
        TrackerType.TILE -> listOf(MakerApp("Ring in Tile app", TILE), MakerApp("Open in Life360", LIFE360))
        TrackerType.SMART_TAG -> listOf(MakerApp("Open in SmartThings", SMARTTHINGS))
        TrackerType.FIND_HUB -> listOf(MakerApp("Open in Find Hub", FIND_HUB))
        else -> emptyList()
    }
}

/**
 * What an NFC tap on a found tracker gave: the web link stored in its NFC chip (an AirTag's
 * opens Apple's page with its serial number), with when and where it was read. [note] is
 * for the serial number or anything else the user wants to keep with it.
 */
data class FoundTag(
    val url: String,
    val timeMs: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val note: String = ""
)

object FoundTagLinks {
    /** Only ordinary web links are offered for opening, never other kinds of links a tag could hold. */
    fun isWebLink(url: String): Boolean {
        val scheme = runCatching { URI(url.trim()).scheme }.getOrNull()?.lowercase()
        return (scheme == "https" || scheme == "http") && host(url) != null
    }

    fun host(url: String): String? = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()?.takeIf { it.isNotEmpty() }

    /** Who made the tag, guessed from the link's web address. */
    fun maker(url: String): String {
        val h = host(url) ?: return "Unknown tag"
        return when {
            h == "apple.com" || h.endsWith(".apple.com") -> "Apple AirTag or Find My item"
            "samsung" in h || "smartthings" in h -> "Samsung SmartTag"
            h == "google.com" || h.endsWith(".google.com") || h.endsWith(".goo.gl") -> "Google Find Hub tracker"
            "tile" in h || "life360" in h -> "Tile"
            else -> h
        }
    }

    /**
     * Apple's page shows the serial number, and the owner's message and part of their phone
     * number if they marked it lost. Other makers' pages show similar details.
     */
    fun whatThePageShows(url: String): String = when (maker(url)) {
        "Apple AirTag or Find My item" ->
            "Apple's page shows the serial number. If the owner marked it as lost, it also shows their message and part of their phone number."
        else -> "The maker's page usually shows the tag's details, and how to reach its owner if it was marked as lost."
    }
}
