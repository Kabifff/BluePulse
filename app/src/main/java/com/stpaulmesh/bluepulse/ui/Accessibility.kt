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

import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

/** Marks a section's title, so a screen reader can jump from one section to the next. */
internal fun Modifier.asHeading(): Modifier = semantics { heading() }

/** Makes a whole row its switch: a bigger target, and a screen reader says what it's for. Give the Switch itself no action. */
internal fun Modifier.switchRow(checked: Boolean, onChange: (Boolean) -> Unit): Modifier =
    toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 48.dp)

/** Keeps a screen reader from repeating what the thing beside it already says. */
internal fun Modifier.quiet(): Modifier = clearAndSetSemantics {}
