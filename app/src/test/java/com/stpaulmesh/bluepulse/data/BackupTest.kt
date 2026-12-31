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

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.SafePlace
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** Backup files: what goes in comes back out, and a bad file never changes anything. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30, 35])
class BackupTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val file get() = Uri.fromFile(File(context.cacheDir, "backup.json"))

    /** One phone's saved data. A new one reads what was saved, like the app starting again. */
    private inner class Phone {
        val settings = SettingsStore(context)
        val history = TrackerHistoryStore(context)
        val tags = FoundTagStore(context)
        val backups = BackupManager(settings, history, tags)
        fun contents() = settings.forBackup().copy(trackerHistory = history.history.value, foundTags = tags.tags.value)
    }

    /** Empties the storage, as on a phone where Blue Pulse was just installed. */
    private fun newPhone(): Phone {
        for (name in listOf("bluepulse_settings", "bluepulse_found_tags")) {
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        File(context.filesDir, "tracker_history.json").delete()
        return Phone()
    }

    /** Every setting is moved off its default, so one that's forgotten shows up. */
    private fun usedPhone() = newPhone().apply {
        settings.setThemeMode(ThemeMode.OLED)
        settings.setDynamicColor(false)
        settings.setAutoReconnect(true)
        settings.setAlertFavorites(false)
        settings.setAlertNewDevices(true)
        settings.setAlertLeftBehind(true)
        settings.scanLogEnabled.set(true)
        settings.scanLogDays.set(30)
        settings.hidLayout.set(listOf("DE"))
        settings.autoConnectOrder.set(listOf(CAR, HEADSET))
        settings.autoConnectWaitSec.set(12)
        settings.autoConnectRounds.set(4)
        settings.autoConnectPreferHigher.set(true)
        settings.autoConnectOnBluetoothOn.set(false)
        settings.earbudsPopup.set(false)
        settings.earDetection.set(true)
        settings.lowBatteryAlert.set(false)
        settings.lowBatteryPercent.set(35)

        settings.claimTracker(KEYS, "Keys 🔑 \"spare\"", "KEY_FINDER")
        settings.setWatch(KEYS, true)
        settings.setFavoriteBattery(KEYS, "LOW")
        settings.markFavoriteSeen(KEYS, 5_000, 44.95, -93.09)
        settings.setTrusted(KEYS, true)
        settings.setFavorite(HEADSET, true)
        settings.addSafePlace(SafePlace("Home", 44.95, -93.09, 300))
        settings.setMacro(1, Macro("Status", "AT+STAT", false))
        settings.setMacro(3, Macro("Reset", "01 FF", true))
        settings.setAudioRule(CAR, AudioRule(80, true))
        settings.setAudioRule(HEADSET, AudioRule(null, true))
        history.record(TAG, TrackerType.AIR_TAG, 1_000, GeoPoint(44.95, -93.09), false)
        history.record(TAG, TrackerType.AIR_TAG, 9_000, GeoPoint(45.10, -93.30), true)
        tags.add(FoundTag("https://found.apple.com/airtag?pi=A", 7_000, 44.0, -93.0))
        tags.setNote(7_000, "H0LXY12AB3CD")
    }

    private fun refused(text: String): String =
        assertThrows(BackupException::class.java) { BackupCodec.decode(text) }.message

    private fun backupJson() = JSONObject(BackupCodec.encode(usedPhone().contents(), 10_000))

    // ---- round trip

    @Test
    fun everythingMovesToANewPhone() {
        val old = usedPhone()
        val before = old.contents()
        old.backups.write(context.contentResolver, file)

        val phone = newPhone()
        assertTrue(phone.contents().favorites.isEmpty())
        val read = phone.backups.read(context.contentResolver, file)
        assertEquals(0, read.skipped)
        assertTrue(phone.contents().favorites.isEmpty()) // reading alone changes nothing
        assertTrue(phone.backups.restore(read.data))

        assertEquals(before, phone.contents()) // right away
        assertEquals(before, Phone().contents()) // and after a restart
        assertTrue(Phone().settings.isTrusted(KEYS))
    }

    @Test
    fun everySettingIsInTheFileAndHasARule() {
        val fresh = newPhone().contents().settings
        assertEquals(BackupCodec.SETTINGS.keys, fresh.keys)
        val used = usedPhone().contents().settings
        fresh.forEach { (key, default) -> assertTrue("$key was left at its default in this test", used[key] != default) }
        // Anything saved that isn't backed up must be left out on purpose.
        val saved = context.getSharedPreferences("bluepulse_settings", Context.MODE_PRIVATE).all.keys
        val parts = setOf("favorites_json", "trusted_devices", "safe_places_json", "terminal_macros", "audio_rules")
        assertEquals(emptySet<String>(), saved - used.keys - parts)
    }

    @Test
    fun replacesALongerFile() {
        val phone = usedPhone()
        File(context.cacheDir, "backup.json").writeText("x".repeat(100_000))
        phone.backups.write(context.contentResolver, file)
        assertEquals(phone.contents(), phone.backups.read(context.contentResolver, file).data)
    }

    @Test
    fun goingOnlineIsNeverRestored() {
        val old = usedPhone()
        old.settings.setUpdatesEnabled(true)
        val json = JSONObject(BackupCodec.encode(old.contents(), 1))
        assertFalse("updates_enabled" in json.toString())
        json.getJSONObject("settings").put("updates_enabled", true)
        val phone = newPhone()
        phone.backups.restore(BackupCodec.decode(json.toString()).data)
        assertFalse(phone.settings.updatesEnabled.value)
    }

    // ---- restoring onto a phone that's in use

    @Test
    fun addsToWhatIsAlreadyThere() {
        val backup = usedPhone().contents()
        val phone = newPhone()
        phone.settings.setFavorite(CAR, true)
        phone.settings.rename(KEYS, "Old name")
        phone.settings.markFavoriteSeen(KEYS, 8_000, 10.0, 20.0)
        phone.settings.setTrusted(CAR, true)
        phone.settings.addSafePlace(SafePlace("Work", 45.0, -93.2, 100))
        phone.settings.setMacro(0, Macro("Mine", "hello"))
        phone.history.record(TAG, TrackerType.AIR_TAG, 20_000, GeoPoint(46.0, -94.0), false)
        phone.tags.add(FoundTag("https://found.apple.com/airtag?pi=B", 90_000))

        phone.backups.restore(backup)
        val s = Phone().settings
        assertEquals(setOf(CAR, KEYS, HEADSET), s.favorites.value.keys)
        val keys = s.favorite(KEYS)!!
        assertEquals("Keys 🔑 \"spare\"", keys.nickname)
        assertTrue(keys.owned)
        assertEquals(8_000L, keys.lastSeenMs) // seen here more recently
        assertEquals(10.0, keys.lat!!, 0.0)
        assertTrue(s.isTrusted(CAR) && s.isTrusted(KEYS))
        assertEquals(listOf("Work", "Home"), s.safePlaces.value.map { it.name })
        assertEquals(listOf("Mine", "Status", "", "Reset"), s.macros.value.map { it.label }.take(4))
        val tag = Phone().history.history.value.single()
        assertEquals(1_000L to 20_000L, tag.firstSeenMs to tag.lastSeenMs)
        assertEquals(3, tag.places.size)
        assertTrue(tag.flagged)
        assertEquals(listOf(90_000L, 7_000L), Phone().tags.tags.value.map { it.timeMs })
    }

    @Test
    fun restoringTwiceChangesNothingMore() {
        val phone = usedPhone()
        val before = phone.contents()
        repeat(2) { phone.backups.restore(before) }
        assertEquals(before, Phone().contents())
    }

    @Test
    fun aFullHistoryKeepsThisPhonesTrackers() {
        val phone = newPhone()
        val small = TrackerHistoryStore(context, maxEntries = 2)
        small.record(TAG, TrackerType.TILE, 1, null, false)
        val others = (1..3).map { TrackerHistoryEntry("AA:BB:CC:00:01:0$it", TrackerType.TILE, 5L, 10L + it, 1, emptyList(), false) }
        assertTrue(small.restore(others))
        assertEquals(setOf(TAG, "AA:BB:CC:00:01:03"), small.history.value.map { it.address }.toSet())
        assertTrue(phone.contents().favorites.isEmpty())
    }

    // ---- bad files

    @Test
    fun otherFilesAreRefused() {
        val message = refused("")
        assertTrue(message, "isn't a Blue Pulse backup" in message)
        for (text in listOf("hello", "[]", "{}", "null", "\u0000\u0001PNG", """{"format":"other","version":1}""", "[".repeat(200_000), "{\"a\":".repeat(100_000))) {
            assertEquals(message, refused(text))
        }
    }

    @Test
    fun aFileCutOffAnywhereIsRefused() {
        val text = backupJson().toString()
        for (end in 0 until text.length step 97) refused(text.take(end))
        val message = refused(text.dropLast(1))
        assertTrue(message, "damaged" in message)
    }

    @Test
    fun aNewerFormatIsRefused() {
        val message = refused(backupJson().put("version", BackupCodec.VERSION + 1).toString())
        assertTrue(message, "newer version" in message)
    }

    @Test
    fun aBadVersionOrPartIsRefused() {
        for (v in listOf(0, -1, "1", 1.5, JSONObject.NULL)) refused(backupJson().put("version", v).toString())
        refused(backupJson().apply { remove("version") }.toString())
        for (part in listOf("settings", "favorites", "trusted", "safePlaces", "macros", "audioRules", "trackerHistory", "foundTags")) {
            val message = refused(backupJson().put(part, 7).toString())
            assertTrue("$part: $message", "damaged" in message)
        }
    }

    @Test
    fun anEmptyBackupIsRefused() {
        assertTrue("nothing in that backup" in refused("""{"format":"bluepulse-backup","version":1}"""))
    }

    @Test
    fun aHugeOrMissingFileIsRefused() {
        val phone = usedPhone()
        val before = phone.contents()
        File(context.cacheDir, "backup.json").writeBytes(ByteArray(BackupCodec.MAX_BYTES + 1) { ' '.code.toByte() })
        assertThrows(BackupException::class.java) { phone.backups.read(context.contentResolver, file) }
        File(context.cacheDir, "backup.json").delete()
        assertThrows(BackupException::class.java) { phone.backups.read(context.contentResolver, file) }
        assertEquals(before, phone.contents())
    }

    @Test
    fun badEntriesAreSkippedAndTheRestIsKept() {
        val json = backupJson()
        json.getJSONObject("settings").put("theme_mode", "PINK").put("low_battery_percent", 900)
            .put("scan_log_days", "7").put("auto_connect_order", "$CAR,nonsense").put("from_a_newer_app", true)
        json.getJSONObject("favorites").put("not an address", JSONObject()).put("AA:BB:CC:00:00:77", 5)
            .put("AA:BB:CC:00:00:78", JSONObject().put("lat", 500).put("lon", 1))
            .put("AA:BB:CC:00:00:79", JSONObject().put("lat", "NaN").put("lon", 1))
        json.getJSONArray("trusted").put(5)
        json.getJSONArray("safePlaces").put(JSONObject().put("name", "Everywhere").put("lat", 1).put("lon", 1).put("radius", 99_999_999))
        json.getJSONObject("audioRules").put("AA:BB:CC:00:00:80", JSONObject().put("volume", 400))
        json.getJSONArray("trackerHistory").put(JSONObject().put("address", TAG)).put("x")
        json.getJSONArray("foundTags").put(JSONObject().put("url", "https://a.b").put("time", -5))

        val read = BackupCodec.decode(json.toString())
        assertEquals(4 + 4 + 1 + 1 + 1 + 2 + 1, read.skipped)
        val good = usedPhone().contents()
        val bad = setOf("theme_mode", "low_battery_percent", "scan_log_days", "auto_connect_order")
        assertEquals(good.copy(settings = good.settings - bad), read.data)

        val phone = newPhone()
        phone.backups.restore(read.data)
        assertEquals(ThemeMode.SYSTEM, phone.settings.themeMode.value)
        assertEquals(20, phone.settings.lowBatteryPercent.value)
        assertEquals(good.favorites, Phone().settings.favorites.value)
    }

    // ---- older files

    @Test
    fun partsMissingFromAnOlderFileStayAsTheyAre() {
        val phone = usedPhone()
        val before = phone.contents()
        val old = """{"format":"bluepulse-backup","version":1,"settings":{"theme_mode":"LIGHT"},
            "favorites":{"aa:bb:cc:00:00:55":{"nickname":"Bike"}}}"""
        val read = BackupCodec.decode("\uFEFF$old")
        assertEquals(0, read.skipped)
        phone.backups.restore(read.data)
        assertEquals(
            before.copy(
                settings = before.settings + ("theme_mode" to "LIGHT"),
                favorites = before.favorites + ("AA:BB:CC:00:00:55" to Favorite("Bike"))
            ),
            Phone().contents()
        )
    }

    /** A file as version 1 writes it. If this fails, files people already saved can't be restored any more. */
    @Test
    fun aVersion1FileStillReads() {
        val v1 = """{"format":"bluepulse-backup","version":1,"created":1767000000000,
            "settings":{"theme_mode":"DARK","dynamic_color":true,"scan_log_days":7,"hid_layout":"UK","auto_connect_order":"$CAR"},
            "favorites":{"$KEYS":{"nickname":"Keys","lastSeenMs":5,"lat":1.5,"lon":2.5,"owned":true,"trackerType":"TILE","battery":"FULL","watch":true}},
            "trusted":["$KEYS"],"safePlaces":[{"name":"Home","lat":1.5,"lon":2.5,"radius":150}],
            "macros":[{"label":"A","value":"b","hex":false}],"audioRules":{"$CAR":{"volume":50,"resume":true}},
            "trackerHistory":[{"address":"$TAG","type":"AIR_TAG","first":1,"last":2,"count":3,"flagged":true,"places":[[1.5,2.5]]}],
            "foundTags":[{"url":"https://found.apple.com/a","time":4,"lat":1.5,"lon":2.5,"note":"n"}]}"""
        val read = BackupCodec.decode(v1)
        assertEquals(0, read.skipped)
        assertEquals(1_767_000_000_000L, read.createdMs)
        assertEquals(
            BackupData(
                settings = mapOf("theme_mode" to "DARK", "dynamic_color" to true, "scan_log_days" to 7, "hid_layout" to "UK", "auto_connect_order" to CAR),
                favorites = mapOf(KEYS to Favorite("Keys", 5, 1.5, 2.5, true, "TILE", "FULL", true)),
                trusted = setOf(KEYS),
                safePlaces = listOf(SafePlace("Home", 1.5, 2.5, 150)),
                macros = listOf(Macro("A", "b")),
                audioRules = mapOf(CAR to AudioRule(50, true)),
                trackerHistory = listOf(TrackerHistoryEntry(TAG, TrackerType.AIR_TAG, 1, 2, 3, listOf(GeoPoint(1.5, 2.5)), true)),
                foundTags = listOf(FoundTag("https://found.apple.com/a", 4, 1.5, 2.5, "n"))
            ),
            read.data
        )
    }

    @Test
    fun foundTagsWithTheSameTimeAreKeptOnce() { // the list on screen needs each time to be different
        val phone = newPhone()
        phone.tags.restore(listOf(FoundTag("https://a.example", 5), FoundTag("https://b.example", 5)))
        assertEquals(1, phone.tags.tags.value.size)
        assertNull(phone.tags.tags.value.single().lat)
        assertEquals(1, JSONArray(context.getSharedPreferences("bluepulse_found_tags", 0).getString("found_tags_json", "")).length())
    }

    @Test
    fun trackerVisitsComeBack_andImpossibleOnesDont() {
        fun entry(vararg v: TrackerVisit) =
            TrackerHistoryEntry(TAG, TrackerType.AIR_TAG, 1, 2, 3, listOf(GeoPoint(1.5, 2.5)), true, v.toList())
        val good = BackupData(trackerHistory = listOf(entry(TrackerVisit(1, 1), TrackerVisit(1, 2, 2, -60, GeoPoint(1.5, 2.5), 15, 1_000))))
        val macros = listOf(Macro("A", "b")) // so the file isn't empty
        assertEquals(good, BackupCodec.decode(BackupCodec.encode(good, 1)).data)
        for (bad in listOf(TrackerVisit(2, 1), TrackerVisit(1, 2, 0), TrackerVisit(1, 2, 1, -60, GeoPoint(95.0, 0.0)))) {
            val read = BackupCodec.decode(BackupCodec.encode(BackupData(macros = macros, trackerHistory = listOf(entry(bad))), 1))
            assertEquals(1, read.skipped)
        }
    }

    private companion object {
        const val KEYS = "AA:BB:CC:00:00:01"
        const val HEADSET = "AA:BB:CC:00:00:02"
        const val CAR = "AA:BB:CC:00:00:03"
        const val TAG = "AA:BB:CC:00:00:04"
    }
}
