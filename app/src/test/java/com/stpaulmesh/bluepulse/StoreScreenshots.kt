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

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.nfc.NfcAdapter
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.RadioKind
import com.stpaulmesh.bluepulse.data.RssiPoint
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.data.ScanState
import com.stpaulmesh.bluepulse.data.WifiScanner
import com.stpaulmesh.bluepulse.data.WifiState
import com.stpaulmesh.bluepulse.data.WifiStatus
import com.stpaulmesh.bluepulse.decoder.BeaconInfo
import com.stpaulmesh.bluepulse.decoder.SensorReading
import com.stpaulmesh.bluepulse.decoder.SensorValue
import com.stpaulmesh.bluepulse.domain.AdvancedInterferenceAnalyzer
import com.stpaulmesh.bluepulse.data.FixTest
import com.stpaulmesh.bluepulse.domain.FixReading
import com.stpaulmesh.bluepulse.decoder.MeshNode
import com.stpaulmesh.bluepulse.domain.FoundTag
import com.stpaulmesh.bluepulse.domain.HeardDevice
import com.stpaulmesh.bluepulse.domain.MakerApps
import com.stpaulmesh.bluepulse.domain.TrackerBattery
import com.stpaulmesh.bluepulse.domain.GeoPoint
import com.stpaulmesh.bluepulse.domain.OwnWifiLink
import com.stpaulmesh.bluepulse.domain.ReceptionMeter
import com.stpaulmesh.bluepulse.domain.RssiSample
import com.stpaulmesh.bluepulse.domain.TrackerAlert
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.domain.WifiAp
import com.stpaulmesh.bluepulse.domain.WifiBand
import com.stpaulmesh.bluepulse.ui.BluePulseRoot
import com.stpaulmesh.bluepulse.ui.MainViewModel
import com.stpaulmesh.bluepulse.ui.MeshState
import com.stpaulmesh.bluepulse.ui.theme.BluePulseTheme
import com.stpaulmesh.bluepulse.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.SensorEventBuilder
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
        battery: TrackerBattery? = null,
    ) = DeviceRecord(
        address = address, name = name, rssi = rssi, txPower = -12,
        estimatedDistanceMeters = AdvancedInterferenceAnalyzer().calculateDistance(rssi),
        rawHex = packet(name, companyId), trackerType = tracker, firstSeenMs = now - firstMin * min, lastSeenMs = now - 2_000,
        seenCount = seen, isConnectable = beacon == null && !tracker.isTracker, isTrusted = false, possibleFollower = follower,
        kind = kind, companyName = company, beacon = beacon, advIntervalMs = interval, isFavorite = favorite, nickname = nickname,
        battery = battery,
    )

    private fun seed() {
        val devices = listOf(
            device("C4:7B:21:9E:04:5A", "Galaxy Buds2 Pro", -48, "Samsung Electronics Co. Ltd.", 0x0075, 42, 1870),
            device("F2:11:8C:3D:7E:90", null, -55, "Tile, Inc.", 0x00FE, 38, 1215, TrackerType.TILE, nickname = "Car keys", favorite = true),
            device("EA:42:0F:61:B3:2C", "JBL Flip 6", -61, "Harman International", 0x0057, 40, 1544),
            device("D8:3A:7C:55:19:E1", null, -66, "Apple, Inc.", 0x004C, 27, 640, TrackerType.AIR_TAG, interval = 2000, follower = true,
                battery = TrackerBattery.LOW),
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
        // A key finder on the gym bag, set to beep if the phone walks away.
        val backpack = "FF:23:10:AB:4C:01"
        ApplicationProvider.getApplicationContext<BluePulseApp>().settings.apply {
            claimTracker(keys, "Car keys", TrackerType.TILE.name)
            markFavoriteSeen(keys, now - 2_000, 44.9537, -93.0900)
            claimTracker(backpack, "Gym bag", TrackerType.KEY_FINDER.name)
            markFavoriteSeen(backpack, now - 25 * min, 44.9537, -93.0900)
            setWatch(backpack, true)
        }

        // The Tile app is installed, so "Ring in Tile app" shows for the car keys.
        val ctx = ApplicationProvider.getApplicationContext<BluePulseApp>()
        val pm = shadowOf(ctx.packageManager)
        listOf(Intent.CATEGORY_INFO, Intent.CATEGORY_LAUNCHER).forEach { cat ->
            pm.addResolveInfoForIntent(
                Intent(Intent.ACTION_MAIN).addCategory(cat).setPackage(MakerApps.TILE),
                ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = MakerApps.TILE; name = "${MakerApps.TILE}.Main" } }
            )
        }
        pm.addActivityIfNotPresent(ComponentName(MakerApps.TILE, "${MakerApps.TILE}.Main"))

        // An NFC phone, and one tracker read by tapping it earlier.
        pm.setSystemFeature(PackageManager.FEATURE_NFC, true)
        runCatching { NfcAdapter.getDefaultAdapter(ctx)?.let { shadowOf(it).setEnabled(true) } }
        ctx.foundTags.add(
            FoundTag(
                "https://found.apple.com/airtag?pid=5500&b=00&pt=004c&fv=00100e10&dg=00&z=00&pi=8f3c1d",
                now - 40 * min, 44.9466, -93.1094, note = "H6WK2LNQ0P3R"
            )
        )

        // A tracker seen on a few outings (downtown, Cathedral Hill, Highland Park).
        val tags = ScanManager.trackerHistory
        tags.clear()
        listOf(GeoPoint(44.9537, -93.0900), GeoPoint(44.9466, -93.1094), GeoPoint(44.9177, -93.1835)).forEachIndexed { i, place ->
            repeat(4) { k -> tags.record("D8:3A:7C:55:19:E1", TrackerType.AIR_TAG, now - (27 - i * 9 - k) * min, place, flagged = i == 2, rssi = -58 - i, accuracyM = 20) }
        }
        tags.record("E1:9C:42:7A:0B:33", TrackerType.SMART_TAG, now - 3 * 60 * min, GeoPoint(44.9407, -93.0979), flagged = false)

        // Wi-Fi around a house: this phone on the home router's 2.4 GHz side, a few neighbors.
        fun ap(bssid: String, ssid: String, ch: Int, rssi: Int, width: Int = 20, center: Int? = null, util: Int? = null, sta: Int? = null) =
            WifiAp(bssid, ssid, WifiBand.frequencyOf24(ch), rssi, width, center ?: WifiBand.frequencyOf24(ch), util, sta, now - 4_000)
        WifiScanner.seed(
            WifiState(
                status = WifiStatus.OK,
                aps = listOf(
                    ap("3C:37:86:5A:10:21", "Ferguson Home", 6, -41, 40, 2447, 58, 9),
                    WifiAp("3C:37:86:5A:10:22", "Ferguson Home-5G", 5745, -49, 80, 5775, lastSeenMs = now - 4_000),
                    ap("A0:40:A0:7C:33:E8", "NETGEAR47", 1, -63, util = 36, sta = 5),
                    ap("FA:8F:CA:21:09:4B", "DIRECT-4B-HP LaserJet", 6, -70),
                    ap("10:56:11:8E:72:C0", "Xfinity", 11, -76),
                    ap("B4:75:0E:2D:91:17", "TP-Link_9117", 11, -84),
                ),
                own = OwnWifiLink("Ferguson Home", "3C:37:86:5A:10:21", 2437, -41),
                lastResultsMs = now - 4_000
            )
        )

        // Nine minutes of Bluetooth reception, with a 25-second drop four minutes ago (a microwave running).
        val meter = ScanManager::class.java.getDeclaredField("reception").apply { isAccessible = true }.get(ScanManager) as ReceptionMeter
        meter.reset()
        val addresses = devices.map { it.address }
        val startSec = now / 1000 - 540
        for (k in 0 until 540) {
            val sec = startSec + k
            val n = if (k in 296..320) 7 else 27 + (k * 7 % 5)
            repeat(n) { j -> meter.record(addresses[j % addresses.size], -66 + j % 7, sec * 1000 + j * 30) }
        }
        meter.tick((startSec + 540) * 1000, valid = true)

        // A rotation sensor, so the finder shows its direction pointer as it does on a phone.
        val sensors = ApplicationProvider.getApplicationContext<BluePulseApp>().getSystemService(SensorManager::class.java)
        shadowOf(sensors).addSensor(ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR))
        // The phone's Bluetooth name, which the beacon screen shows.
        val app = ApplicationProvider.getApplicationContext<BluePulseApp>()
        shadowOf(app).grantPermissions(android.Manifest.permission.BLUETOOTH_CONNECT)
        @Suppress("MissingPermission")
        ScanManager.bluetoothAdapter?.setName("Pixel 8")
    }

    /** [store] false: a check picture for the build folder, not the store listing. */
    private fun shoot(name: String, dark: Boolean = true, store: Boolean = true, fontScale: Float = 1f, before: () -> Unit = {},
        content: (@androidx.compose.runtime.Composable () -> Unit)? = null, steps: () -> Unit = {}) {
        assumeTrue("Run with -Pbp.shots", System.getProperty("bp.shots") == "on")
        seed()
        before()
        val app = ApplicationProvider.getApplicationContext<BluePulseApp>()
        // Not through a factory: the shared one keeps the first test's app, and its settings, for all of them.
        val vm = MainViewModel(app)
        compose.setContent {
            BluePulseTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    if (content != null) content() else BluePulseRoot(
                        viewModel = vm, withBluetooth = {}, onExportCsv = {}, onOpenMap = { _, _, _ -> }, onMessage = {},
                        onShareText = { _, _ -> }, onSendFile = {}, onShareApp = {}, onMakeDiscoverable = {}, onOpenBluetoothSettings = {}
                    )
                }
            }
        }
        compose.waitForIdle()
        steps()
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        root.draw(canvas)
        // An open dialog is its own window: draw it on top, centered, over a dimmed screen.
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let { d ->
            canvas.drawColor(0x99000000.toInt())
            canvas.save()
            canvas.translate((root.width - d.width) / 2f, (root.height - d.height) / 2f)
            d.draw(canvas)
            canvas.restore()
        }
        val dir = File(System.getProperty("user.dir"), if (store) "../fastlane/metadata/android/en-US/images/phoneScreenshots" else "build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Scrolls the scan list until [text] is the first row on screen. */
    private fun scrollTo(text: String) {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text))
        compose.waitForIdle()
    }

    /** Scrolls the scan list so its "Devices" heading is at the top. */
    private fun scrollToDevices() {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Devices (", substring = true))
        compose.waitForIdle()
    }

    private fun open(text: String) {
        // Lazy lists only hold the rows on screen, so scroll the list to the row first.
        runCatching { compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text)) }
        val node = compose.onAllNodes(hasText(text)).onFirst()
        runCatching { node.performScrollTo() } // inside a scrolling column (the device screen)
        // A semantic click: a row scrolled just under the bottom bar would hand a touch to the bar instead.
        node.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** A bottom-bar tab: no scrolling. */
    private fun tab(text: String) {
        compose.onAllNodes(hasText(text)).onFirst().performClick()
        compose.waitForIdle()
    }

    /** Opens the interference tab and waits for its first report. */
    private fun interference() {
        tab("Noise")
        compose.waitUntil(20_000) {
            compose.onAllNodes(hasText("Interference: ", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    @Test fun s1_scan() = shoot("1_scan")
    @Test fun s2_devices() = shoot("2_devices") { scrollTo("LE-Bose QC45") }
    // The list's heading at the top, so "Car keys" (a favorite, listed first) is in full view.
    @Test fun s3_device() = shoot("3_device") { scrollToDevices(); open("Car keys") }
    @Test fun s4_finder() = shoot("4_finder", before = ::sweptBefore) { openFinder(); sweep() }
    @Test fun s5_trackers() = shoot("5_trackers") { tab("Trackers") }
    @Test fun s6_beacon() = shoot("6_beacon") { tab("Tools"); open("Beacons & virtual peripheral") }
    @Test fun s7_light() = shoot("7_light", dark = false)
    @Test fun s8_interference() = shoot("8_interference") { interference() }
    @Test fun s9_interference_fixes() = shoot("9_interference_fixes") {
        interference()
        open("How to fix")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Open Wi-Fi settings"))
        compose.waitForIdle()
    }

    // Check pictures (build/screens), not for the store.
    @Test fun c1_interference_sources() = shoot("c1_sources", store = false) {
        interference()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Bluetooth reception"))
        compose.waitForIdle()
    }
    @Test fun c2_meter() = shoot("c2_meter", store = false) { interference(); open("Reception meter") }
    @Test fun c3_wifi_finder() = shoot("c3_wifi_finder", store = false) { interference(); open("Find") }
    private fun openFinder() {
        scrollToDevices(); open("Car keys")
        open("Find this device (direction pointer)")
    }
    /** The first time: the instructions are open. */
    @Test fun c11_finder_first() = shoot("c11_finder_first", store = false) { openFinder() }
    /** Beeps and vibration on, in light. */
    @Test fun c12_finder_light() = shoot("c12_finder_light", dark = false, store = false, before = ::sweptBefore) {
        openFinder(); open("Beep"); open("Vibrate")
    }
    @Test fun c13_finder_large_text() = shoot("c13_finder_large_text", store = false, fontScale = 1.6f, before = ::sweptBefore) { openFinder() }
    @Test fun c14_finder_details() = shoot("c14_finder_details", store = false, before = ::sweptBefore) {
        openFinder()
        compose.onAllNodes(hasText("Proximity Radar")).onFirst().performScrollTo()
        compose.waitForIdle()
    }
    /** After a full turn with the keys at 100°, now facing 60°: the arrow points 40° to the right. */
    private fun sweep() {
        open("Start sweep")
        @Suppress("UNCHECKED_CAST")
        val samples = ScanManager::class.java.getDeclaredField("_samples").apply { isAccessible = true }.get(ScanManager) as MutableSharedFlow<RssiPoint>
        fun face(deg: Int) {
            repeat(20) { sendHeading(deg) } // the compass reading is smoothed
            val towardKeys = kotlin.math.cos(Math.toRadians(deg - 100.0))
            samples.tryEmit(RssiPoint("F2:11:8C:3D:7E:90", System.currentTimeMillis(), (-66 + 7 * towardKeys).toInt()))
            compose.waitForIdle()
        }
        (0..720 step 5).forEach(::face)
        (0..60 step 5).forEach(::face)
        compose.onAllNodes(hasText("Turn right", substring = true)).onFirst().assertExists()
    }
    /** The phone upright, screen toward you, facing [deg]. */
    private fun sendHeading(deg: Int) {
        val half = Math.toRadians(-deg / 2.0)
        val r = kotlin.math.sqrt(0.5)
        val c = (kotlin.math.cos(half) * r).toFloat()
        val s = (kotlin.math.sin(half) * r).toFloat()
        val manager = ApplicationProvider.getApplicationContext<BluePulseApp>().getSystemService(SensorManager::class.java)
        val event = SensorEventBuilder.newBuilder().setValues(floatArrayOf(c, s, s, c))
            .setSensor(manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)!!).build()
        shadowOf(manager).sendSensorEventToListeners(event)
    }
    private fun sweptBefore() {
        ApplicationProvider.getApplicationContext<BluePulseApp>().settings.setFinderHelpSeen()
        val ctx = ApplicationProvider.getApplicationContext<BluePulseApp>()
        shadowOf(ctx.getSystemService(android.os.VibratorManager::class.java).defaultVibrator).setHasVibrator(true)
    }
    @Test fun c4_light() = shoot("c4_light", dark = false, store = false) { interference() }
    @Test fun c5_my_trackers() = shoot("c5_my_trackers", store = false) {
        tab("Trackers")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Nearby right now", substring = true))
        compose.waitForIdle()
    }
    @Test fun c6_found_tag() = shoot("c6_found_tag", store = false) { tab("Trackers"); open("Found a tracker? Tap it with your phone (NFC)") }
    @Test fun c7_nearby_battery() = shoot("c7_nearby_battery", store = false) {
        tab("Trackers")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("battery low", substring = true))
        compose.waitForIdle()
    }
    /** GitHub build only: Settings and My trackers once signed in to Tile (made-up saved Tile, no real key). */
    private fun signedInToTile() {
        ApplicationProvider.getApplicationContext<BluePulseApp>().getSharedPreferences("bluepulse_tile_keys", 0).edit()
            .putString("tiles", "[{\"id\":\"a1b2c3d4e5f60718\",\"name\":\"Car keys\",\"key\":\"\"}]").commit()
    }
    @Test fun g1_tile_card() = shoot("g1_tile_card", store = false) {
        assumeTrue(BuildConfig.UPDATE_REPO.isNotEmpty())
        tab("Settings")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Ring your Tiles"))
        compose.waitForIdle()
    }
    @Test fun g2_tile_ring() = shoot("g2_tile_ring", store = false, before = ::signedInToTile) {
        assumeTrue(BuildConfig.UPDATE_REPO.isNotEmpty())
        tab("Trackers")
    }
    @Test fun c9_status_open() = shoot("c9_status_open", dark = false, store = false) { open("Status: MEDIUM") }
    @Test fun c10_large_text() = shoot("c10_large_text", store = false, fontScale = 1.6f) { scrollTo("Galaxy Buds2 Pro") }
    @Test fun c8_settings() = shoot("c8_settings", store = false) {
        tab("Settings")
        compose.onAllNodes(hasText("Safe places", substring = true)).onFirst().performScrollTo()
        compose.waitForIdle()
    }
    @Test fun c16_backup() = shoot("c16_backup", store = false) {
        tab("Settings")
        compose.onAllNodes(hasText("Save backup…")).onFirst().performScrollTo()
        compose.waitForIdle()
    }
    private fun fixReading(scale: Double, minutesAgo: Int, channel: Int, width: Int) = FixReading(
        now - minutesAgo * min, List(6) { 10.0 },
        listOf(80, 62, 45, 30, 22, 14, 9, 8).mapIndexed { i, n ->
            "D$i" to HeardDevice(List(6) { b -> ((n + (i + b) % 3) * scale).toInt() }, -62.0)
        }.toMap(),
        listOf("This phone's Wi-Fi: 2.4 GHz", "Your router on 2.4 GHz: channel $channel, $width MHz wide")
    )
    private fun fixTest(name: String, dark: Boolean = true, fontScale: Float = 1f, test: FixTest) = shoot(
        name, dark, store = false, fontScale = fontScale,
        before = { ApplicationProvider.getApplicationContext<BluePulseApp>().fixTest.save(test) }
    ) { interference(); open(if (test.before == null) "Test a fix" else "Continue the test") }
    @Test fun c17_fix_start() = fixTest("c17_fix_start", test = FixTest())
    @Test fun c18_fix_change() = fixTest("c18_fix_change", dark = false, test = FixTest(fixReading(1.0, 4, 6, 40)))
    @Test fun c19_fix_result() = fixTest("c19_fix_result", test = FixTest(fixReading(1.0, 9, 6, 40), fixReading(1.45, 1, 11, 20)))
    @Test fun c20_fix_result_large() =
        fixTest("c20_fix_result_large", dark = false, fontScale = 1.6f, test = FixTest(fixReading(1.0, 9, 6, 40), fixReading(0.6, 1, 11, 20)))
    @Test fun c21_fix_card() = shoot("c21_fix_card", store = false) {
        interference()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Before/after test"))
        compose.waitForIdle()
    }
    private fun trackerReport(scroll: Int) {
        tab("Trackers")
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Report"))
        compose.onAllNodes(hasText("Report")).onFirst().performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Trackers in the report")).fetchSemanticsNodes().isNotEmpty() }
        Thread.sleep(800)
        compose.waitForIdle()
        if (scroll > 0) compose.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(scroll)
        compose.waitForIdle()
    }
    @Test fun c22_report() = shoot("c22_report", store = false) { trackerReport(0) }
    @Test fun c23_report_preview() = shoot("c23_report_preview", dark = false, store = false) { trackerReport(9) }
    @Test fun c24_report_large() = shoot("c24_report_large", dark = false, store = false, fontScale = 1.6f) { trackerReport(0) }

    /** A home with a few Bluetooth sensors, added to the usual devices. */
    private fun homeSensors() {
        fun r(brand: String?, title: String, vararg v: SensorValue) = SensorReading(brand, title, v.toList())
        fun t(c: Double) = SensorValue("Temperature", c, SensorValue.CELSIUS)
        fun h(p: Double) = SensorValue("Humidity", p, "%")
        fun b(p: Double) = SensorValue("Battery", p, "%", 0)
        val sensors = listOf(
            device("CB:B8:33:4C:88:4F", null, -52, "Ruuvi", 0x0499, 30, 900).copy(sensor = r("Ruuvi", "RuuviTag", t(24.3), h(53.5),
                SensorValue("Pressure", 1000.4, "hPa"), SensorValue("Battery voltage", 2.977, "V", 2), SensorValue("Acceleration", 1.04, "g", 2), SensorValue("Movements counted", 66.0, decimals = 0))),
            device("A4:C1:38:0C:27:62", "GVH5075_2762", -58, "Govee", 0xEC88, 30, 900).copy(sensor = r("Govee", "Govee H5075", t(21.3), h(44.2), b(100.0))),
            device("60:EF:AB:42:1A:01", "Back door", -63, null, 0xFFFF, 30, 900).copy(
                sensor = r(null, "BTHome sensor", SensorValue("Window", text = "Open"), b(93.0)), lastSeenMs = now - 200_000),
            device("5A:58:2D:34:12:5F", null, -71, "Xiaomi", 0x038F, 30, 900).copy(sensor = SensorReading("Xiaomi", "Xiaomi CGG1", encrypted = true)),
        )
        @Suppress("UNCHECKED_CAST")
        val state = ScanManager::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(ScanManager) as MutableStateFlow<ScanState>
        state.value = state.value.let { it.copy(devices = (it.devices + sensors).sortedByDescending { d -> d.rssi }) }
    }
    private fun onlySensors() { scrollToDevices(); open("Filters"); open("Sensors") }
    private fun scrollToSensor() { compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Xiaomi CGG1")); compose.waitForIdle() }
    @Test fun c25_sensors() = shoot("c25_sensors", store = false, before = ::homeSensors) { onlySensors(); scrollToSensor() }
    @Test fun c26_sensors_large() = shoot("c26_sensors_large", dark = false, store = false, fontScale = 1.6f, before = ::homeSensors) { onlySensors(); scrollToSensor() }
    @Test fun c27_sensor_page() = shoot("c27_sensor_page", dark = false, store = false, before = ::homeSensors) { onlySensors(); open("RuuviTag") }
    @Test fun c28_sensor_locked() = shoot("c28_sensor_locked", store = false, before = ::homeSensors) { onlySensors(); open("Xiaomi CGG1") }
    @Test fun c29_sensor_page_large() = shoot("c29_sensor_page_large", store = false, fontScale = 1.6f, before = ::homeSensors) { onlySensors(); open("RuuviTag") }

    /** Three weeks at home: quiet mornings, busy evenings, busiest on Fridays, and a microwave oven at six. */
    private fun noise(days: Int) {
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val byHour = mapOf(6 to 4, 7 to 7, 8 to 11, 9 to 12, 10 to 10, 11 to 11, 12 to 15, 13 to 13, 14 to 12, 15 to 14, 16 to 17, 17 to 21, 18 to 25, 19 to 24, 20 to 20, 21 to 15, 22 to 9, 23 to 5)
        for (back in days downTo 1) {
            val date = today.minusDays(back.toLong())
            val friday = date.dayOfWeek == java.time.DayOfWeek.FRIDAY
            byHour.filterKeys { (it * 7 + back) % 5 != 0 }.forEach { (hour, usual) ->
                val from = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
                repeat(90) { ScanManager.noiseHistory.second(from + it * 1000L, usual + (hour * 3 + back) % 4 + if (friday) 6 else 0) }
                if (hour == 18 && back % 3 == 0) ScanManager.noiseHistory.drop(from)
            }
        }
        ScanManager.noiseHistory.flush()
    }
    private fun noiseHistory(name: String, days: Int = 21, dark: Boolean = true, fontScale: Float = 1f, scroll: String? = null) = shoot(
        name, dark, store = false, fontScale = fontScale, before = { noise(days) }
    ) {
        interference(); open("See history")
        scroll?.let { compose.onAllNodes(hasText(it)).onFirst().performScrollTo() }
        compose.waitForIdle()
    }
    @Test fun c30_noise() = noiseHistory("c30_noise")
    @Test fun c31_noise_light() = noiseHistory("c31_noise_light", dark = false, scroll = "Clear history")
    @Test fun c32_noise_large() = noiseHistory("c32_noise_large", dark = false, fontScale = 1.6f, scroll = "Clear history")
    @Test fun c33_noise_learning() = noiseHistory("c33_noise_learning", days = 1)
    @Test fun c34_noise_card() = shoot("c34_noise_card", store = false, before = { noise(21) }) {
        interference()
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("See history"))
        compose.waitForIdle()
    }

    private fun hiker() = device("DC:54:75:6E:11:2A", "BASE_c3d4", -57, null, 0xFFFF, 30, 900).copy(isMeshtastic = true, isConnectable = true)
    private fun withMeshNode() {
        @Suppress("UNCHECKED_CAST")
        val state = ScanManager::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(ScanManager) as MutableStateFlow<ScanState>
        state.value = state.value.let { it.copy(devices = (it.devices + hiker()).sortedByDescending { d -> d.rssi }) }
    }
    private fun meshList() = com.stpaulmesh.bluepulse.domain.MeshNodeList(
        own = MeshNode(0xA1B2C3D4, "Base Station", "BASE", "HELTEC V3", "Router", batteryPercent = 87, voltage = 4.05f, channelUse = 12.5f,
            airTime = 1.3f, uptimeSeconds = 200_000, latitude = 44.9537, longitude = -93.09),
        others = listOf(
            MeshNode(0x42, "Hilltop repeater", "HILL", "RAK4631", "Router", snr = 6.25f, hopsAway = 0, lastHeardMs = now - 4 * min, batteryPercent = 64, latitude = 44.9466, longitude = -93.1094),
            MeshNode(0x43, "Trail backpack", "PACK", "TRACKER T1000 E", "Tracker", snr = -7.5f, hopsAway = 0, lastHeardMs = now - 31 * min),
            MeshNode(0x44, "Riverside", "RIVR", "T ECHO", "Client", hopsAway = 2, lastHeardMs = now - 95 * min),
            MeshNode(0x45, "Minneapolis gateway", "MPLS", "STATION G2", "Client", hopsAway = 3, viaInternet = true, lastHeardMs = now - 5 * 60 * min),
            MeshNode(0x5E21F0AB, lastHeardMs = now - 9 * 24 * 60 * min, hopsAway = 4),
        ), readMs = now
    )
    private fun meshShot(name: String, state: MeshState, dark: Boolean = true, fontScale: Float = 1f) =
        shoot(name, dark, store = false, fontScale = fontScale, content = { com.stpaulmesh.bluepulse.ui.MeshNodesScreen("BASE_c3d4", state, {}, {}) })
    @Test fun c35_mesh() = meshShot("c35_mesh", MeshState("", list = meshList()))
    @Test fun c36_mesh_light() = meshShot("c36_mesh_light", MeshState("", reading = true, count = 41, list = meshList()), dark = false)
    @Test fun c37_mesh_large() = meshShot("c37_mesh_large", MeshState("", list = meshList()), dark = false, fontScale = 1.6f)
    @Test fun c38_mesh_reading() = meshShot("c38_mesh_reading", MeshState("", reading = true))
    @Test fun c39_mesh_error() = meshShot("c39_mesh_error", MeshState("", error = com.stpaulmesh.bluepulse.domain.MeshNodeReader.IN_USE))
    @Test fun c40_mesh_device() = shoot("c40_mesh_device", store = false, before = ::withMeshNode) { scrollToDevices(); open("BASE_c3d4") }
    @Test fun c41_mesh_row() = shoot("c41_mesh_row", store = false, dark = false, before = ::withMeshNode) { scrollToDevices(); open("Filters"); open("Meshtastic"); scrollTo("BASE_c3d4"); compose.onAllNodes(hasScrollAction()).onFirst().performScrollToIndex(5) }

    // Wide screens and charts
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun c42_tablet() = shoot("c42_tablet", store = false) { open("Car keys") }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun c43_tablet_light() = shoot("c43_tablet_light", dark = false, store = false)
    @Test @Config(qualifiers = "w800dp-h1280dp-xhdpi") fun c44_tablet_upright() = shoot("c44_tablet_upright", store = false) { interference() }
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun c45_phone_sideways() = shoot("c45_phone_sideways", dark = false, store = false) { open("Car keys") }
    @Test fun c46_signal_chart() = shoot("c46_signal_chart", store = false) {
        scrollToDevices(); open("Car keys"); compose.onAllNodes(hasText("Signal in dBm: higher is stronger")).onFirst().performScrollTo()
    }
    private fun batteries(): List<com.stpaulmesh.bluepulse.domain.BatteryReading> = (0..40).map { i ->
        com.stpaulmesh.bluepulse.domain.BatteryReading("buds", "Galaxy Buds2 Pro", now - (40 - i) * 4 * 60 * min, 100 - (i % 14) * 6, false)
    }
    private fun batteryShot(name: String, dark: Boolean, scale: Float) = shoot(name, dark, store = false, fontScale = scale, content = {
        val r = batteries()
        com.stpaulmesh.bluepulse.ui.BatteryScreen(com.stpaulmesh.bluepulse.domain.BatteryStats.summarize(r)?.let(::listOf).orEmpty(), r, false, 20, {}, {}, {}, {}, {}, {})
    }) { open("Galaxy Buds2 Pro") }
    @Test fun c47_battery_chart() = batteryShot("c47_battery_chart", true, 1f)
    @Test fun c48_battery_chart_large() = batteryShot("c48_battery_chart_large", false, 1.6f)
    @Test fun c49_plotter() = shoot("c49_plotter", store = false, content = {
        androidx.compose.material3.Surface { com.stpaulmesh.bluepulse.ui.LineChart(List(3) { s -> List(60) { i -> 40f + s * 15 + 12 * kotlin.math.sin(i / (6f + s)) } }) }
    })
}
