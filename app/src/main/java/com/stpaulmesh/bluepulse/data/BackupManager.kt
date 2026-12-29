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

import android.content.ContentResolver
import android.net.Uri
import java.io.IOException

/**
 * Saves settings, favorites and trackers to a file the user picked, and puts them back. Only Android's
 * file picker is involved: no permissions, and no internet.
 */
class BackupManager(
    private val settings: SettingsStore,
    private val trackerHistory: TrackerHistoryStore,
    private val foundTags: FoundTagStore
) {
    private fun collect(): BackupData =
        settings.forBackup().copy(trackerHistory = trackerHistory.history.value, foundTags = foundTags.tags.value)

    /** Throws when the file can't be written. */
    fun write(resolver: ContentResolver, uri: Uri, nowMs: Long = System.currentTimeMillis()) {
        val bytes = BackupCodec.encode(collect(), nowMs).toByteArray(Charsets.UTF_8)
        // "wt" empties the file first: the user may have picked an older, longer backup to replace.
        val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("No access to the file")
        out.use { it.write(bytes) }
    }

    /** Reads and checks a file without changing anything. Throws [BackupException] with a message for the user. */
    fun read(resolver: ContentResolver, uri: Uri): ReadBackup = try {
        val input = resolver.openInputStream(uri) ?: throw IOException("No access to the file")
        input.use { BackupCodec.decode(it) }
    } catch (e: BackupException) {
        throw e
    } catch (_: Exception) { // moved, deleted, or its app gave up
        throw BackupException("Couldn't open that file. Nothing was changed.")
    }

    /** False if the phone couldn't save everything (a full disk); restoring again is safe. */
    fun restore(data: BackupData): Boolean {
        val a = settings.restore(data)
        val b = trackerHistory.restore(data.trackerHistory)
        val c = foundTags.restore(data.foundTags)
        return a && b && c
    }
}
