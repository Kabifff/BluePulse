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
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef

enum class NfcStatus { NONE, OFF, ON }

/** Reads the web link a tracker keeps in its NFC chip (AirTags, SmartTag2 and others in lost mode). */
object NfcTagReader {
    fun status(context: Context): NfcStatus {
        val adapter = runCatching { NfcAdapter.getDefaultAdapter(context) }.getOrNull() ?: return NfcStatus.NONE
        return if (adapter.isEnabled) NfcStatus.ON else NfcStatus.OFF
    }

    /**
     * The first web link stored on the tag, or null if it holds none. Runs on a background thread.
     * Anyone can write a tag, so other kinds of link (a phone number, an app's own scheme) don't count.
     */
    fun readLink(tag: Tag): String? {
        val ndef = Ndef.get(tag) ?: return null
        val message = ndef.cachedNdefMessage ?: runCatching {
            ndef.connect()
            ndef.ndefMessage
        }.getOrNull().also { runCatching { ndef.close() } }
        return message?.records?.firstNotNullOfOrNull { r ->
            runCatching { r.toUri() }.getOrNull()
                ?.takeIf { it.scheme.equals("https", ignoreCase = true) || it.scheme.equals("http", ignoreCase = true) }
                ?.toString()
        }
    }
}
