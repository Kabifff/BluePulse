/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colors with a meaning of their own, outside Material's scheme. Each set is readable as text on its theme's cards. */
@Immutable
data class PulseColors(val low: Color, val medium: Color, val high: Color, val severe: Color, val tracker: Color)

val DarkPulseColors = PulseColors(
    low = Color(0xFF8BD08E),
    medium = Color(0xFFFFCA28),
    high = Color(0xFFFFB074),
    severe = Color(0xFFFFA39B),
    tracker = Color(0xFFE1A8EA)
)

val LightPulseColors = PulseColors(
    low = Color(0xFF1B5E20),
    medium = Color(0xFF6B4700),
    high = Color(0xFF8A3400),
    severe = Color(0xFF9B1313),
    tracker = Color(0xFF6A1B7A)
)

val LocalPulseColors = staticCompositionLocalOf { DarkPulseColors }

val LevelLow: Color @Composable @ReadOnlyComposable get() = LocalPulseColors.current.low
val LevelMedium: Color @Composable @ReadOnlyComposable get() = LocalPulseColors.current.medium
val LevelHigh: Color @Composable @ReadOnlyComposable get() = LocalPulseColors.current.high
val LevelSevere: Color @Composable @ReadOnlyComposable get() = LocalPulseColors.current.severe
val TrackerAccent: Color @Composable @ReadOnlyComposable get() = LocalPulseColors.current.tracker

/** Vivid versions for dots and icons that sit next to text saying the same thing. Too faint for text itself. */
val DotLow = Color(0xFF43A047)
val DotMedium = Color(0xFFF9A825)
val DotHigh = Color(0xFFEF6C00)
val DotSevere = Color(0xFFE53935)

/** Background of "Stop" buttons, in every theme. Goes with white text. */
val StopRed = Color(0xFFC62828)
