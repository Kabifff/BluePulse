/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.update

import org.junit.Assert.assertEquals
import org.junit.Test

class NoApkMessageTest {
    @Test
    fun saysWhenTheReleaseOnlyHasATestBuild() {
        assertEquals(
            "The latest release only has a test build for Android, which can't be installed as an update.",
            GithubAppUpdater.noApkMessage(listOf("BluePulse-1.5.0-test.apk", "BluePulse-Setup-1.5.0.exe"))
        )
    }

    @Test
    fun saysWhenTheReleaseHasNoApkAtAll() {
        val none = "The latest release has no Android APK attached."
        assertEquals(none, GithubAppUpdater.noApkMessage(listOf("BluePulse-Setup-1.5.0.exe")))
        assertEquals(none, GithubAppUpdater.noApkMessage(emptyList()))
    }
}
