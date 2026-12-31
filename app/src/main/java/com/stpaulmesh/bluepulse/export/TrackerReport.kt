/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.export

import com.stpaulmesh.bluepulse.data.TrackerHistoryEntry
import com.stpaulmesh.bluepulse.data.TrackerHistoryStore
import com.stpaulmesh.bluepulse.data.TrackerVisit
import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.TrackerDetectorEngine
import com.stpaulmesh.bluepulse.domain.SafePlace
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** What the user picked for a report. */
data class ReportChoice(
    val addresses: Set<String>,
    /** Found trackers, by the time they were read. */
    val foundTags: Set<Long> = emptySet(),
    val notes: String = "",
    val hideSafePlaces: Boolean = true,
    val createdMs: Long
)

/** The parts of a report, top to bottom. How they look is up to [ReportPdf]. */
sealed interface ReportBlock {
    data class Title(val text: String) : ReportBlock
    data class Heading(val text: String) : ReportBlock
    data class Paragraph(val text: String) : ReportBlock
    data class Fact(val label: String, val value: String) : ReportBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : ReportBlock
}

/**
 * Writes down what the phone recorded about trackers, for the police or anyone else the user wants to show.
 * It keeps to what was recorded, says how sure each thing is, and keeps the user's own words apart from it.
 */
class TrackerReport(
    private val safePlaces: List<SafePlace>,
    /** The phone and app that made the records. */
    private val recordedBy: String,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val locale: Locale = Locale.getDefault()
) {
    private val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
    private val timeOnly = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)

    fun build(choice: ReportChoice, history: List<TrackerHistoryEntry>, foundTags: List<FoundTag>): List<ReportBlock> {
        val trackers = history.filter { it.address in choice.addresses }.sortedBy { it.firstSeenMs }
        val tags = foundTags.filter { it.timeMs in choice.foundTags }.sortedBy { it.timeMs }
        val places = Places(if (choice.hideSafePlaces) safePlaces else emptyList())
        return buildList {
            add(ReportBlock.Title("Bluetooth tracker report"))
            add(ReportBlock.Fact("Created", at(choice.createdMs)))
            add(ReportBlock.Fact("Recorded by", recordedBy))
            add(ReportBlock.Fact("Times", "In the time zone ${zone.id}, by the phone's clock"))
            if (choice.notes.isNotBlank()) {
                add(ReportBlock.Heading("Notes, written by the phone's user"))
                add(ReportBlock.Paragraph(choice.notes.trim()))
            }
            trackers.forEachIndexed { i, t -> tracker(t, if (trackers.size > 1) "Tracker ${i + 1}: " else "", places) }
            tags.forEach { foundTag(it, places) }
            if (trackers.isNotEmpty()) {
                add(ReportBlock.Heading("How to read this"))
                limits(places.anyHidden).forEach { add(ReportBlock.Paragraph("• $it")) }
            }
        }
    }

    private fun MutableList<ReportBlock>.tracker(t: TrackerHistoryEntry, prefix: String, places: Places) {
        add(ReportBlock.Heading(prefix + t.type.label))
        add(ReportBlock.Fact("Bluetooth address", t.address))
        add(ReportBlock.Fact("First heard", at(t.firstSeenMs)))
        add(ReportBlock.Fact("Last heard", at(t.lastSeenMs)))
        add(ReportBlock.Fact("Recorded", if (t.timesSeen == 1) "Once" else "${t.timesSeen} times (at most once every 30 seconds)"))
        add(
            ReportBlock.Fact(
                "Following alert",
                if (t.flagged) "Yes: it stayed near this phone for 10 minutes or more, or was near it in 3 or more places"
                else "No"
            )
        )
        val shown = t.visits.map { it to places.describe(it.where, it.accuracyM) }
        // Older versions kept places without times, so those can only be listed.
        val untimed = t.places.filter { p -> t.visits.none { v -> v.where != null && near(v.where, p) } }
            .map { places.describe(it, null) }.distinct()
        val spots = (shown.map { it.second } + untimed).mapNotNull { it.name }.distinct()
        if (spots.isNotEmpty()) {
            val apart = places.farthestApart(t.visits.mapNotNull { it.where } + t.places)
            add(ReportBlock.Fact("Places", "${spots.size}" + if (apart >= 400) ", up to ${distance(apart)} apart" else ""))
        }
        if (shown.isNotEmpty()) {
            add(
                ReportBlock.Table(
                    listOf("When", "Where the phone was", "Strongest signal"),
                    shown.map { (v, place) -> listOf(during(v), place.text + staleness(v, place), v.rssi?.let { "$it dBm" } ?: "Not kept") }
                )
            )
        }
        if (untimed.isNotEmpty()) {
            add(ReportBlock.Paragraph("Also heard here, but the time wasn't kept:\n" + untimed.joinToString("\n") { it.text }))
        }
        if (t.visits.sumOf { it.count } < t.timesSeen) {
            add(ReportBlock.Paragraph("Not every time it was recorded is listed: the details of some earlier ones weren't kept."))
        }
    }

    private fun MutableList<ReportBlock>.foundTag(tag: FoundTag, places: Places) {
        add(ReportBlock.Heading("Tracker found and read with the phone (NFC)"))
        add(ReportBlock.Fact("Read", at(tag.timeMs)))
        if (tag.lat != null && tag.lon != null) add(ReportBlock.Fact("Where the phone was", places.describe(GeoPoint(tag.lat, tag.lon), null).text))
        add(ReportBlock.Fact("Link stored in it", tag.url))
        if (tag.note.isNotBlank()) add(ReportBlock.Fact("User's note", tag.note))
    }

    private fun limits(hidden: Boolean) = listOfNotNull(
        "A row is a time the tracker was heard in one place, with no gap longer than ${TrackerHistoryStore.VISIT_GAP_MS / 60_000} minutes. " +
            "When nothing is listed, the app may not have been scanning, so it doesn't mean the tracker was gone.",
        "Positions are the phone's, not the tracker's, and approximate. The number after ± is how far off Android said it might be.",
        "A signal closer to 0 is stronger. Around −50 dBm is usually within a few steps, and −90 dBm is far away or behind walls.",
        "Many trackers change their Bluetooth address, some every 15 minutes, so one tracker can appear under several addresses and " +
            "the address alone doesn't identify it. The serial number does: its maker can match it to an owner when the police ask.",
        "Someone else's tracker can be near for ordinary reasons, like a neighbor's keys or another passenger's bag. " +
            "This report shows what was heard, not who owns the tracker or why it was there.",
        "The records are kept on the phone by its user's app and aren't certified by anyone.",
        if (hidden) "Exact positions near the user's saved places, such as home, were left out on purpose." else null
    )

    private fun during(v: TrackerVisit): String {
        val a = Instant.ofEpochMilli(v.firstMs).atZone(zone)
        val b = Instant.ofEpochMilli(v.lastMs).atZone(zone)
        return when {
            v.lastMs - v.firstMs < 60_000 -> dateTime.format(a)
            a.toLocalDate() == b.toLocalDate() -> "${dateTime.format(a)} to ${timeOnly.format(b)}"
            else -> "${dateTime.format(a)} to ${dateTime.format(b)}"
        }
    }

    private fun at(ms: Long) = dateTime.format(Instant.ofEpochMilli(ms).atZone(zone))

    private fun staleness(v: TrackerVisit, place: Place): String =
        if (place.name != null && v.fixAgeMs >= OLD_FIX_MS) "\nPosition was ${v.fixAgeMs / 60_000} minutes old" else ""

    private fun distance(m: Double) = String.format(locale, "%.1f km (%.1f mi)", m / 1000, m / 1609.344)

    private data class Place(val name: String?, val text: String)

    /** Names places A, B, C… across the whole report, so the same place is easy to spot. */
    private inner class Places(private val hidden: List<SafePlace>) {
        private val known = mutableListOf<GeoPoint>()
        var anyHidden = false
            private set

        fun describe(p: GeoPoint?, accuracyM: Int?): Place {
            if (p == null) return Place(null, "Position not known")
            safePlace(p, accuracyM ?: 0)?.let {
                anyHidden = true
                return Place("safe:${it.name}", "${it.name} (position left out)")
            }
            var i = known.indexOfFirst { near(it, p) }
            if (i < 0) {
                known += p
                i = known.lastIndex
            }
            val name = letters(i)
            // A dot whatever the language: this is the form map apps take.
            val spot = String.format(Locale.ROOT, "%.5f, %.5f", p.lat, p.lon)
            return Place(name, "Place $name: $spot" + (accuracyM?.let { " (±$it m)" } ?: ""))
        }

        fun farthestApart(points: List<GeoPoint>): Double {
            val open = points.filter { safePlace(it, 0) == null }.distinct()
            return open.maxOfOrNull { a -> open.maxOf { b -> TrackerDetectorEngine.distanceMeters(a, b) } } ?: 0.0
        }

        /** Wider than the place itself: a rough position a street away would still give a home away. */
        private fun safePlace(p: GeoPoint, accuracyM: Int): SafePlace? = hidden.firstOrNull {
            TrackerDetectorEngine.distanceMeters(GeoPoint(it.lat, it.lon), p) <= maxOf(it.radiusM.toDouble(), NEAR_M) + accuracyM
        }
    }

    private companion object {
        const val NEAR_M = 400.0
        const val OLD_FIX_MS = 5 * 60_000L

        fun near(a: GeoPoint, b: GeoPoint) = TrackerDetectorEngine.distanceMeters(a, b) < NEAR_M

        /** A to Z, then AA, AB… */
        fun letters(i: Int): String = (if (i >= 26) letters(i / 26 - 1) else "") + ('A' + i % 26)
    }
}
