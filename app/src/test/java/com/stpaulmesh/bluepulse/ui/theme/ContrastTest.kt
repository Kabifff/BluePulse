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

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.stpaulmesh.bluepulse.ui.BADGE_TINT
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text must reach WCAG AA contrast (4.5:1) in the app's own themes. */
class ContrastTest {
    private val themes = listOf(
        Triple("dark", StandardDarkColorScheme, DarkPulseColors),
        Triple("OLED", OledColorScheme, DarkPulseColors),
        Triple("light", LightColorScheme, LightPulseColors)
    )

    private fun check(what: String, text: Color, background: Color) {
        val a = text.luminance() + 0.05f
        val b = background.luminance() + 0.05f
        val ratio = maxOf(a, b) / minOf(a, b)
        assertTrue("$what is only ${"%.2f".format(ratio)}:1", ratio >= 4.5f)
    }

    private fun accents(s: ColorScheme, p: PulseColors) = mapOf(
        "low" to p.low, "medium" to p.medium, "high" to p.high, "severe" to p.severe, "tracker" to p.tracker,
        "primary" to s.primary, "secondary" to s.secondary, "tertiary" to s.tertiary
    )

    @Test fun badgesOnCards() = themes.forEach { (name, s, p) ->
        val card = s.surfaceContainerHighest
        accents(s, p).forEach { (accent, c) ->
            check("$name $accent text", c, card)
            check("$name $accent badge", c, c.copy(alpha = BADGE_TINT).compositeOver(card))
        }
    }

    @Test fun trackerBadgeOnFollowerCard() = themes.forEach { (name, s, p) ->
        val card = p.tracker.copy(alpha = 0.18f).compositeOver(s.surface)
        check("$name tracker badge", p.tracker, p.tracker.copy(alpha = BADGE_TINT).compositeOver(card))
    }

    @Test fun buttonsAndSecondaryText() {
        themes.forEach { (name, s, _) ->
            check("$name primary button", s.onPrimary, s.primary)
            check("$name selected chip", s.onSecondaryContainer, s.secondaryContainer)
            check("$name secondary text", s.onSurfaceVariant, s.surfaceContainerHighest)
        }
        check("stop button", Color.White, StopRed)
    }
}
