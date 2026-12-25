/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoConnectPlanTest {
    private val order = listOf("buds", "car", "speaker")
    private val paired = setOf("buds", "car", "speaker")

    @Test
    fun triesEveryPairedDeviceInOrder() {
        assertEquals(order, AutoConnectPlan.candidates(order, paired, emptySet(), preferHigher = false))
        assertEquals(listOf("buds", "speaker"), AutoConnectPlan.candidates(order, setOf("buds", "speaker"), emptySet(), false))
    }

    @Test
    fun leavesAConnectedDeviceAloneUnlessAskedToPreferHigher() {
        assertEquals(emptyList<String>(), AutoConnectPlan.candidates(order, paired, setOf("buds"), false))
        assertEquals(emptyList<String>(), AutoConnectPlan.candidates(order, paired, setOf("speaker"), false))
        assertEquals(listOf("buds", "car"), AutoConnectPlan.candidates(order, paired, setOf("speaker"), true))
        assertEquals(emptyList<String>(), AutoConnectPlan.candidates(order, paired, setOf("buds"), true))
    }

    @Test
    fun ignoresDevicesOutsideTheList() {
        assertEquals(order, AutoConnectPlan.candidates(order, paired + "tv", setOf("tv"), false))
    }
}
