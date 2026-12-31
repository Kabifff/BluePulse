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

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.data.DeviceRecord
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.data.ScanState
import com.stpaulmesh.bluepulse.domain.TrackerType
import com.stpaulmesh.bluepulse.ui.BluePulseRoot
import com.stpaulmesh.bluepulse.ui.MainViewModel
import com.stpaulmesh.bluepulse.ui.theme.BluePulseTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The whole app, on a phone and on wide screens. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class WholeAppTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Suppress("UNCHECKED_CAST")
    private val scan = ScanManager::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(ScanManager) as MutableStateFlow<ScanState>

    private fun device(address: String, name: String?, rssi: Int, type: TrackerType = TrackerType.STANDARD_BLE) = DeviceRecord(
        address = address, name = name, rssi = rssi, txPower = null, estimatedDistanceMeters = 2.0, rawHex = "020106", trackerType = type,
        firstSeenMs = System.currentTimeMillis() - 60_000, lastSeenMs = System.currentTimeMillis(), seenCount = 5, isConnectable = true,
        isTrusted = false, possibleFollower = false
    )

    @Before fun start() {
        scan.value = ScanState(devices = listOf(
            device("AA:00:00:00:00:01", "Speaker", -50), device("AA:00:00:00:00:02", "Lamp", -60),
            device("AA:00:00:00:00:03", null, -70, TrackerType.TILE), device("AA:00:00:00:00:04", "BASE_c3d4", -65).copy(isMeshtastic = true)
        ))
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<BluePulseApp>())
        compose.setContent {
            BluePulseTheme(dynamicColor = false) {
                BluePulseRoot(vm, { it() }, {}, { _, _, _ -> }, {}, { _, _ -> }, {}, {}, {}, {})
            }
        }
        compose.waitForIdle()
    }

    @After fun clear() { scan.value = ScanState() }

    private fun tab(name: String) { compose.onAllNodesWithText(name).onLast().performClick(); compose.waitForIdle() }
    private fun open(text: String) {
        runCatching { compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text)) }
        compose.onAllNodesWithText(text).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }
    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    private val place = SemanticsMatcher("anything with an action") {
        SemanticsActions.OnClick in it.config || SemanticsProperties.ToggleableState in it.config || SemanticsActions.SetProgress in it.config
    }
    private fun SemanticsNode.named() = listOf(
        config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }, config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(),
        config.getOrNull(SemanticsProperties.EditableText)?.text
    ).any { !it.isNullOrBlank() }

    /** Everything you can press, switch or slide says what it is, all the way down the screen. */
    private fun checkNames(screen: String) {
        val seen = mutableSetOf<String>()
        fun look() = compose.onAllNodes(place).fetchSemanticsNodes().forEach { n ->
            assertTrue("$screen: a control without a name at ${n.boundsInRoot}: ${n.config}", n.named() || SemanticsActions.SetText in n.config)
            seen += n.config.toString().take(80)
        }
        look()
        val lists = compose.onAllNodes(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
        if (lists.fetchSemanticsNodes().isNotEmpty()) {
            for (i in 0 until 40 step 3) {
                if (runCatching { lists.onFirst().performSemanticsAction(SemanticsActions.ScrollToIndex) { it(i) } }.isFailure) break
                compose.waitForIdle()
                look()
            }
        }
        assertTrue("$screen has controls", seen.isNotEmpty())
    }

    @Test fun everyControlHasAName() {
        checkNames("Scan")
        open("Filters"); checkNames("Scan filters")
        open("Speaker"); checkNames("Device")
        compose.onNodeWithContentDescription("Back").performClick()
        for (t in listOf("Noise", "Trackers", "Tools", "Settings")) { tab(t); checkNames(t) }
        for (tool in listOf("Battery history", "Scan log", "Auto-connect audio", "Earbuds battery & ear detection")) {
            tab("Tools"); open(tool); checkNames(tool)
            compose.onNodeWithContentDescription("Back").performClick()
        }
    }

    @Test fun aMeshtasticNodeShowsItsBadge() {
        assertEquals("only in the row: the filters are closed", 1, compose.onAllNodesWithText("Meshtastic", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    /** Looking at a device used to clear the search and scroll back to the top. */
    @Test fun theListIsAsYouLeftIt() {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)).onFirst().performTextInput("lamp")
        open("Lamp")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Devices (1 of 4)").assertIsDisplayed()
        tab("Tools"); tab("Scan")
        compose.onNodeWithText("Devices (1 of 4)").assertIsDisplayed()
    }

    @Test fun onAPhoneTheDeviceTakesTheScreen() {
        open("Speaker")
        assertEquals(0, count("Devices (4)"))
        assertEquals("no tabs on a device page", 0, count("Tools"))
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land") fun aPhoneOnItsSide() = sideBySide()

    @Test @Config(qualifiers = "w1280dp-h800dp-land") fun onATabletTheListStays() = sideBySide()

    private fun sideBySide() {
        compose.onNodeWithText("Pick a device to see its details here.").assertIsDisplayed()
        open("Speaker")
        compose.onNodeWithText("Devices (4)").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        open("Lamp")
        assertEquals("the row and the page's title", 2, count("Lamp"))
        assertEquals("only the row now", 1, count("Speaker"))
        tab("Tools")
        assertEquals(0, count("Devices (4)"))
        tab("Scan")
        compose.onNodeWithText("Pick a device to see its details here.").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w700dp-h1000dp") fun aSmallTabletHasTheTabsAtTheSide() {
        val tools = compose.onAllNodesWithText("Tools").onFirst().fetchSemanticsNode().boundsInRoot
        val root = compose.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("$tools", tools.right < root.width / 5)
        open("Speaker")
        assertEquals(0, count("Devices (4)"))
    }
}
