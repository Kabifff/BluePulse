/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse

import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.RadioKind
import com.stpaulmesh.bluepulse.data.RssiPoint
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.data.ScanState
import com.stpaulmesh.bluepulse.decoder.BeaconInfo
import com.stpaulmesh.bluepulse.domain.AdvancedInterferenceAnalyzer
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.RssiSample
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.ui.BluePulseRoot
import com.stpaulmesh.bluepulse.ui.MainViewModel
import com.stpaulmesh.bluepulse.ui.theme.BluePulseTheme
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSensor
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Draws the real app screens with made-up nearby devices, for the store listing (1080 × 1920).
 * Skipped unless run with -Pbp.shots:  ./gradlew :app:testDebugUnitTest --tests '*StoreScreenshots*' -Pbp.shots
 * The pictures go to fastlane/metadata/android/en-US/images/phoneScreenshots.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi")
class StoreScreenshots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = System.currentTimeMillis()
    private val min = 60_000L

    /** An advertising packet: flags, the name, Tx power and maker data, as a phone would hear it. */
    private fun packet(name: String?, company: Int, tx: Int = -12): String {
        val out = mutableListOf(0x02, 0x01, 0x06)
        if (name != null) { out += name.length + 1; out += 0x09; out += name.map { it.code } }
        out += listOf(0x02, 0x0A, tx and 0xFF)
        out += listOf(0x05, 0xFF, company and 0xFF, company shr 8, 0x02, 0x15)
        return out.joinToString("") { "%02X".format(it) }
    }

    private fun device(
        address: String, name: String?, rssi: Int, company: String?, companyId: Int, firstMin: Long, seen: Int,
        tracker: TrackerType = TrackerType.STANDARD_BLE, nickname: String? = null, favorite: Boolean = false,
        beacon: BeaconInfo? = null, kind: RadioKind = RadioKind.LE, interval: Long? = 100, follower: Boolean = false,
    ) = DeviceRecord(
        address = address, name = name, rssi = rssi, txPower = -12,
        estimatedDistanceMeters = AdvancedInterferenceAnalyzer().calculateDistance(rssi),
        rawHex = packet(name, companyId), trackerType = tracker, firstSeenMs = now - firstMin * min, lastSeenMs = now - 2_000,
        seenCount = seen, isConnectable = beacon == null && !tracker.isTracker, isTrusted = false, possibleFollower = follower,
        kind = kind, companyName = company, beacon = beacon, advIntervalMs = interval, isFavorite = favorite, nickname = nickname,
    )

    private fun seed() {
        val devices = listOf(
            device("C4:7B:21:9E:04:5A", "Galaxy Buds2 Pro", -48, "Samsung Electronics Co. Ltd.", 0x0075, 42, 1870),
            device("F2:11:8C:3D:7E:90", null, -55, "Tile, Inc.", 0x00FE, 38, 1215, TrackerType.TILE, nickname = "Car keys", favorite = true),
            device("EA:42:0F:61:B3:2C", "JBL Flip 6", -61, "Harman International", 0x0057, 40, 1544),
            device("D8:3A:7C:55:19:E1", null, -66, "Apple, Inc.", 0x004C, 27, 640, TrackerType.AIR_TAG, interval = 2000, follower = true),
            device("5C:E9:1B:20:AF:07", "Pixel Watch 2", -69, "Google", 0x00E0, 41, 1690),
            device("00:1B:66:A4:C2:38", "Kitchen thermometer", -74, "Nordic Semiconductor ASA", 0x0059, 33, 980,
                beacon = BeaconInfo.EddystoneTlm(2950, 21.5, 48_211, 86_400.0)),
            device("AC:23:3F:7D:61:9B", "Lobby beacon", -79, "Kontakt Micro-Location Sp. z o.o.", 0x0471, 36, 1102,
                beacon = BeaconInfo.IBeacon("F7826DA6-4FA2-4E98-8024-BC5B71E0893E", 1, 12, -59)),
            device("74:D4:23:0E:58:C6", "LE-Bose QC45", -84, "Bose Corporation", 0x009E, 18, 310),
            device("38:F9:D3:A1:6C:42", "DESKTOP-GARAGE", -88, "Microsoft", 0x0006, 6, 44, kind = RadioKind.CLASSIC, interval = null),
        )
        val report = AdvancedInterferenceAnalyzer().analyze(devices.map { RssiSample(it.address, it.rssi) }, now)
        val alert = TrackerAlert("D8:3A:7C:55:19:E1", TrackerType.AIR_TAG, now - 27 * min, now - 2_000, 640, true, 3)
        @Suppress("UNCHECKED_CAST")
        val state = ScanManager::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(ScanManager) as MutableStateFlow<ScanState>
        state.value = ScanState(isScanning = true, devices = devices, report = report, followerAlerts = listOf(alert))

        // The last minute of the car keys' signal, for the device and finder graphs.
        @Suppress("UNCHECKED_CAST")
        val history = ScanManager::class.java.getDeclaredField("rssiHistory").apply { isAccessible = true }.get(ScanManager)
            as ConcurrentHashMap<String, ArrayDeque<RssiPoint>>
        val keys = "F2:11:8C:3D:7E:90"
        history[keys] = ArrayDeque((60 downTo 1).map { s ->
            RssiPoint(keys, now - s * 1_000L, (-71 + (60 - s) * 16 / 60 + (if (s % 3 == 0) -2 else 1)).coerceAtMost(-52))
        })

        // The car keys' Tile is the user's own, so it's listed under "My trackers".
        ApplicationProvider.getApplicationContext<BluePulseApp>().settings.apply {
            claimTracker(keys, "Car keys", TrackerType.TILE.name)
            markFavoriteSeen(keys, now - 2_000, 44.9537, -93.0900)
        }

        // A tracker seen on a few outings (downtown, Cathedral Hill, Highland Park).
        val tags = ScanManager.trackerHistory
        tags.clear()
        listOf(GeoPoint(44.9537, -93.0900), GeoPoint(44.9466, -93.1094), GeoPoint(44.9177, -93.1835)).forEachIndexed { i, place ->
            repeat(4) { k -> tags.record("D8:3A:7C:55:19:E1", TrackerType.AIR_TAG, now - (27 - i * 9 - k) * min, place, flagged = i == 2) }
        }
        tags.record("E1:9C:42:7A:0B:33", TrackerType.SMART_TAG, now - 3 * 60 * min, GeoPoint(44.9407, -93.0979), flagged = false)

        // A rotation sensor, so the finder shows its direction pointer as it does on a phone.
        val sensors = ApplicationProvider.getApplicationContext<BluePulseApp>().getSystemService(SensorManager::class.java)
        shadowOf(sensors).addSensor(ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR))
        // The phone's Bluetooth name, which the beacon screen shows.
        val app = ApplicationProvider.getApplicationContext<BluePulseApp>()
        shadowOf(app).grantPermissions(android.Manifest.permission.BLUETOOTH_CONNECT)
        @Suppress("MissingPermission")
        ScanManager.bluetoothAdapter?.setName("Pixel 8")
    }

    private fun shoot(name: String, dark: Boolean = true, steps: () -> Unit = {}) {
        assumeTrue("Run with -Pbp.shots", System.getProperty("bp.shots") == "on")
        seed()
        val app = ApplicationProvider.getApplicationContext<BluePulseApp>()
        val vm = ViewModelProvider.AndroidViewModelFactory.getInstance(app).create(MainViewModel::class.java)
        compose.setContent {
            BluePulseTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColor = false) {
                BluePulseRoot(
                    viewModel = vm, withBluetooth = {}, onExportCsv = {}, onOpenMap = { _, _, _ -> }, onMessage = {},
                    onShareText = { _, _ -> }, onSendFile = {}, onShareApp = {}, onMakeDiscoverable = {}, onOpenBluetoothSettings = {}
                )
            }
        }
        compose.waitForIdle()
        steps()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bmp))
        val dir = File(System.getProperty("user.dir"), "../fastlane/metadata/android/en-US/images/phoneScreenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Scrolls the scan list until [text] is the first row on screen. */
    private fun scrollTo(text: String) {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
        compose.waitForIdle()
    }

    /** Scrolls the scan list so its "Detected RF Sources" heading is at the top. */
    private fun scrollToDevices() {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(5)
        compose.waitForIdle()
    }

    private fun open(text: String) {
        val node = compose.onAllNodes(hasText(text)).onFirst()
        runCatching { node.performScrollTo() } // inside a scrolling column (the device screen)
        node.performClick()
        compose.waitForIdle()
    }

    @Test fun s1_scan() = shoot("1_scan")
    @Test fun s2_devices() = shoot("2_devices") { scrollTo("LE-Bose QC45") }
    // The list's heading at the top, so "Car keys" (a favorite, listed first) is in full view.
    @Test fun s3_device() = shoot("3_device") { scrollToDevices(); open("Car keys") }
    @Test fun s4_finder() = shoot("4_finder") {
        scrollToDevices(); open("Car keys")
        open("Find this device (direction pointer)")
    }
    @Test fun s5_trackers() = shoot("5_trackers") { open("Trackers") }
    @Test fun s6_beacon() = shoot("6_beacon") { open("Beacon") }
    @Test fun s7_light() = shoot("7_light", dark = false)
}
