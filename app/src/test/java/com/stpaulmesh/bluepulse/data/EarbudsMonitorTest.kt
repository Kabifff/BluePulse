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
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.domain.EarbudsReading
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class EarbudsMonitorTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val mine = "AA:BB:CC:DD:EE:01"
    private val heard = mutableListOf<EarbudsReading>()

    /** AirPods Pro, both in ear, 90 % / 80 %. */
    private val message = ByteArray(27).also {
        byteArrayOf(0x07, 25, 0x01, 0x0E, 0x20, 0x2B, 0x89.toByte(), 0x05).copyInto(it)
    }

    @Before
    fun setUp() {
        EarbudsMonitor.init(context, SettingsStore(context))
        EarbudsMonitor.onReading = { heard += it }
    }

    @After
    fun tearDown() {
        EarbudsMonitor.onAudioDeviceDisconnected(mine)
        EarbudsMonitor.setLooking(false)
    }

    @Test
    fun aStrangersEarbudsAreShownButNotRecorded() {
        EarbudsMonitor.onAdvertisement(message, -50, 1_000)
        assertNotNull(EarbudsMonitor.reading.value)
        assertEquals(0, heard.size)

        EarbudsMonitor.onAudioDeviceConnected(mine, "My AirPods")
        assertNull("may be the stranger's", EarbudsMonitor.reading.value)
        EarbudsMonitor.onAdvertisement(message, -50, 2_000)
        assertEquals(90, heard.single().left)
    }

    @Test
    fun onlyTheConnectedPairsAddressDisconnectsIt() {
        EarbudsMonitor.onAudioDeviceConnected(mine, "My AirPods")
        EarbudsMonitor.onAudioDeviceDisconnected("AA:BB:CC:DD:EE:02")
        assertEquals("My AirPods", EarbudsMonitor.connectedName.value)
        EarbudsMonitor.onAudioDeviceDisconnected(mine)
        assertNull(EarbudsMonitor.connectedName.value)
    }

    @Test
    fun theConnectionSurvivesANewProcessButNotAReboot() {
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 5)
        EarbudsMonitor.onAudioDeviceConnected(mine, "My AirPods")
        EarbudsMonitor.init(context, SettingsStore(context))
        assertEquals("My AirPods", EarbudsMonitor.connectedName.value)

        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 6)
        EarbudsMonitor.init(context, SettingsStore(context))
        assertNull(EarbudsMonitor.connectedName.value)
    }
}
