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
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ScanLogTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun exported(address: String? = null) = JSONObject(ScanLog.export(context.cacheDir, address)!!.readText())

    @Test
    fun exportIsValidJsonWithEveryEntry() {
        ScanLog.init(context, SettingsStore(context).also { it.scanLogEnabled.set(true) })
        ScanLog.clear()
        assertEquals(0, exported().getJSONArray("entries").length())

        val now = System.currentTimeMillis()
        ScanLog.record("AA:BB:CC:DD:EE:01", "Say \"hi\"", -50, now)
        ScanLog.record("AA:BB:CC:DD:EE:02", null, -70, now)
        val all = exported()
        assertEquals("Blue Pulse", all.getString("app"))
        assertEquals(2, all.getJSONArray("entries").length())

        val one = exported("AA:BB:CC:DD:EE:01").getJSONArray("entries")
        assertEquals(1, one.length())
        assertEquals("Say \"hi\"", one.getJSONObject(0).getString("n"))

        ScanLog.clear()
        assertEquals(0, ScanLog.entries().count())
    }
}
