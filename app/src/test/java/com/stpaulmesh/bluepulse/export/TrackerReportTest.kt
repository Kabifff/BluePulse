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

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.data.TrackerHistoryEntry
import com.stpaulmesh.bluepulse.data.TrackerVisit
import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.SafePlace
import com.stpaulmesh.bluepulse.domain.TrackerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrackerReportTest {
    private val min = 60_000L
    private val t0 = 1_767_200_400_000L // Dec 31, 2025, 11:00 AM in Chicago
    private val home = GeoPoint(44.94660, -93.10940)
    private val cafe = GeoPoint(44.95370, -93.09000)
    private val gym = GeoPoint(44.91770, -93.18350)
    private val tag = "D8:3A:7C:55:19:E1"

    private val follower = TrackerHistoryEntry(
        tag, TrackerType.AIR_TAG, t0, t0 + 200 * min, 90, listOf(home, cafe, gym), true,
        listOf(
            TrackerVisit(t0, t0 + 40 * min, 60, -48, home, 18),
            TrackerVisit(t0 + 60 * min, t0 + 75 * min, 20, -61, cafe, 25, 12 * min),
            TrackerVisit(t0 + 100 * min, t0 + 100 * min, 1, null, null),
            TrackerVisit(t0 + 190 * min, t0 + 200 * min, 9, -55, GeoPoint(44.95375, -93.09010), 30)
        )
    )
    private val safeHome = SafePlace("Home", home.lat + 0.001, home.lon)

    private fun report(
        choice: ReportChoice = ReportChoice(setOf(tag), createdMs = t0 + 300 * min),
        history: List<TrackerHistoryEntry> = listOf(follower),
        tags: List<FoundTag> = emptyList(),
        safe: List<SafePlace> = emptyList()
    ) = TrackerReport(safe, "Blue Pulse on a Test Phone", ZoneId.of("America/Chicago"), Locale.US).build(choice, history, tags)

    private fun List<ReportBlock>.text() = joinToString("\n") {
        when (it) {
            is ReportBlock.Title -> it.text
            is ReportBlock.Heading -> it.text
            is ReportBlock.Paragraph -> it.text
            is ReportBlock.Fact -> "${it.label}: ${it.value}"
            is ReportBlock.Table -> it.rows.joinToString("\n") { r -> r.joinToString(" | ") }
        }
    }.replace('\u202f', ' ')

    @Test
    fun saysWhenWhereAndHowSure() {
        val t = report().text()
        listOf(
            "Bluetooth address: $tag",
            "Dec 31, 2025, 11:00 AM to 11:40 AM | Place A: 44.94660, -93.10940 (±18 m) | -48 dBm",
            "Place B: 44.95370, -93.09000 (±25 m)\nPosition was 12 minutes old | -61 dBm",
            "Dec 31, 2025, 12:40 PM | Position not known | Not kept",
            "Place B: 44.95375, -93.09010 (±30 m) | -55 dBm", // the same place, back again
            "Also heard here, but the time wasn't kept:\nPlace C: 44.91770, -93.18350",
            "Places: 3, up to 8.4 km (5.2 mi) apart",
            "Following alert: Yes",
            "America/Chicago"
        ).forEach { assertTrue("Missing: $it\n\n$t", it in t) }
        assertFalse("Everything was listed", "Not every time" in t)
    }

    @Test
    fun homeIsLeftOut_everywhere_unlessAsked() {
        val tags = listOf(FoundTag("https://found.apple.com/airtag?pid=1", t0, home.lat, home.lon, "SERIAL1"))
        val choice = ReportChoice(setOf(tag), setOf(t0), createdMs = t0)
        val hidden = report(choice, tags = tags, safe = listOf(safeHome)).text()
        assertTrue(hidden, "Home (position left out) | -48 dBm" in hidden)
        assertFalse(hidden, "44.946" in hidden)
        assertFalse(hidden, "93.109" in hidden)
        assertTrue(hidden, "left out on purpose" in hidden)
        assertTrue(hidden, "SERIAL1" in hidden)
        val shown = report(choice.copy(hideSafePlaces = false), tags = tags, safe = listOf(safeHome)).text()
        assertTrue(shown, "44.94660, -93.10940" in shown)
        assertFalse(shown, "left out on purpose" in shown)
    }

    @Test
    fun aRoughPositionNearHomeIsLeftOutToo() {
        val rough = follower.copy(places = emptyList(), visits = listOf(TrackerVisit(t0, t0, 1, -60, GeoPoint(home.lat + 0.01, home.lon), 1_500)))
        assertFalse("44.95" in report(history = listOf(rough), safe = listOf(safeHome)).text())
    }

    @Test
    fun onlyWhatWasPicked_andTheUsersWordsKeptApart() {
        val other = follower.copy(address = "OTHER", visits = emptyList(), flagged = false)
        val r = report(ReportChoice(setOf(tag), notes = "Under the seat", createdMs = t0), listOf(follower, other))
        assertFalse("OTHER" in r.text())
        val i = r.indexOf(ReportBlock.Paragraph("Under the seat"))
        assertEquals(ReportBlock.Heading("Notes, written by the phone's user"), r[i - 1])
    }

    /** Long tables and notes run over several pages, and nothing is drawn outside the margins. */
    @Test
    fun longReportsFitTheirPages() {
        val long = follower.copy(visits = List(120) { TrackerVisit(t0 + it * 30 * min, t0 + it * 30 * min + 10 * min, 20, -60 - it % 20, if (it % 2 == 0) cafe else gym, 20) }, places = listOf(cafe, gym))
        val blocks = report(ReportChoice(setOf(tag), notes = "I found it under the driver's seat. ".repeat(110), createdMs = t0), listOf(long))
        for (locale in listOf(Locale.US, Locale.GERMANY)) {
            val pdf = ReportPdf.of(blocks, "Footer", locale)
            assertEquals(if (locale == Locale.US) 612 to 792 else 595 to 842, pdf.width to pdf.height)
            assertTrue("${pdf.pages.size}", pdf.pages.size in 4..10)
            pdf.pages.forEachIndexed { n, page ->
                val b = Bitmap.createBitmap(pdf.width, pdf.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                page.draw(Canvas(b))
                var ink = 0
                for (y in 0 until b.height) for (x in 0 until b.width) if (b.getPixel(x, y) != Color.WHITE) {
                    ink++
                    assertTrue("Page ${n + 1}: ink at $x, $y", x in 45..(pdf.width - 45) && y in 45..(pdf.height - 30))
                }
                assertTrue("Page ${n + 1} is empty", ink > 500)
            }
        }
        save("long", blocks)
        save("short", report(ReportChoice(setOf(tag), setOf(t0), "Found under the driver's seat after work.", createdMs = t0 + 300 * min),
            tags = listOf(FoundTag("https://found.apple.com/airtag?pid=5500&pi=8f3c1d", t0, cafe.lat, cafe.lon, "H6WK2LNQ0P3R")), safe = listOf(safeHome)))
    }

    /** Pictures for looking at, in the build folder. (Robolectric can't write a PDF, only draw its pages.) */
    private fun save(name: String, blocks: List<ReportBlock>) {
        val pdf = ReportPdf.of(blocks, "Bluetooth tracker report, made with Blue Pulse", Locale.US)
        File("build/reports").mkdirs()
        pdf.pages.take(2).forEachIndexed { i, page ->
            val b = Bitmap.createBitmap(pdf.width * 2, pdf.height * 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            page.draw(Canvas(b).apply { scale(2f, 2f) })
            File("build/reports/tracker-$name-${i + 1}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
