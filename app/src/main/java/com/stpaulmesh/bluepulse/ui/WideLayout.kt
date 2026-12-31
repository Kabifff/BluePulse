/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** From this width the tabs stand at the side: a phone on its side, a small tablet. */
internal const val RAIL_DP = 600

/** From this width a list and the device you pick from it fit next to each other: a tablet, an open foldable. */
internal const val TWO_PANE_DP = 840

/** Lines of text get hard to read beyond this, so one screen alone stays this wide, in the middle. */
private val ReadingWidth = 720.dp

@Composable
internal fun OnePane(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = ReadingWidth).fillMaxSize()) { content() }
    }
}

/** [list] on the left, and [detail] on the right once something is picked. */
@Composable
internal fun TwoPanes(list: @Composable () -> Unit, detail: (@Composable () -> Unit)?) {
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(0.46f).fillMaxHeight().consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.End))) { list() }
        VerticalDivider()
        Box(
            Modifier.weight(0.54f).fillMaxHeight().consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.Start)),
            contentAlignment = Alignment.Center
        ) {
            if (detail != null) detail()
            else Text(
                "Pick a device to see its details here.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(32.dp)
            )
        }
    }
}
