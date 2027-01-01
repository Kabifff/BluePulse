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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.BuildConfig
import com.stpaulmesh.bluepulse.update.ReleaseInfo
import com.stpaulmesh.bluepulse.update.UpdateInterval
import com.stpaulmesh.bluepulse.update.UpdateMode
import com.stpaulmesh.bluepulse.update.UpdateState

/** Settings card for the GitHub updater (GitHub build only): manual check + opt-in auto-check/auto-install with schedule. */
@Composable
fun UpdatesCard(
    mode: UpdateMode,
    checkOnStartup: Boolean,
    interval: UpdateInterval,
    state: UpdateState,
    onSelectMode: (UpdateMode) -> Unit,
    onCheckOnStartup: (Boolean) -> Unit,
    onSelectInterval: (UpdateInterval) -> Unit,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit
) {
    val autoEnabled = mode != UpdateMode.MANUAL
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Updates", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
            Text(
                "Manual by default — Blue Pulse only checks automatically if you opt in below. " +
                    "All downloads are verified against the release SHA-256 and signing key before Android asks you to confirm.",
                style = MaterialTheme.typography.bodySmall
            )

            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                UpdateMode.entries.forEach { option ->
                    val selected = option == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onSelectMode(option) }
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(option.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (autoEnabled) {
                Text(
                    "Automatic check schedule",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .toggleable(
                            value = checkOnStartup,
                            role = Role.Checkbox,
                            onValueChange = onCheckOnStartup
                        )
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(checked = checkOnStartup, onCheckedChange = null)
                    Text("Check on startup", style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    "Check frequency: ${interval.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    UpdateInterval.entries.forEach { item ->
                        val sel = item == interval
                        val shape = RoundedCornerShape(8.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(shape)
                                .background(
                                    if (sel) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = if (sel) 1.5.dp else 1.dp,
                                    color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = shape
                                )
                                .selectable(
                                    selected = sel,
                                    role = Role.RadioButton,
                                    onClick = { onSelectInterval(item) }
                                )
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = item.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            when (state) {
                UpdateState.Idle -> Text("Installed: ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
                UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.padding(end = 12.dp))
                    Text("Checking…")
                }
                is UpdateState.UpToDate -> Text("You're up to date (${state.currentVersion}).", style = MaterialTheme.typography.bodyMedium)
                is UpdateState.Available -> {
                    ReleaseSummary(state.release)
                    Button(onClick = onDownload) {
                        Text("Download ${state.release.version}" + sizeLabel(state.release))
                    }
                }
                is UpdateState.Downloading -> {
                    Text("Downloading ${state.release.version}…")
                    val p = state.progress
                    if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is UpdateState.ReadyToInstall -> {
                    Text(
                        "${state.release.version} is downloaded and verified" +
                            (if (state.release.sha256 != null) " (checksum matched)." else "."),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = onInstall) { Text("Install update") }
                }
                is UpdateState.NeedsPermission -> {
                    Text(
                        "Allow \"Install unknown apps\" for Blue Pulse in the screen that opened (you only do this once), " +
                            "then come back and tap Install.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = onInstall) { Text("Install update") }
                }
                is UpdateState.Installing -> Text(
                    "Confirm the install on Android's screen. Blue Pulse restarts when it's done; your settings are kept.",
                    style = MaterialTheme.typography.bodyMedium
                )
                is UpdateState.Failed -> {
                    Text(state.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    state.release?.let { OutlinedButton(onClick = onDownload) { Text("Try download again") } }
                }
            }

            if (state !is UpdateState.Checking && state !is UpdateState.Downloading && state !is UpdateState.Installing) {
                OutlinedButton(onClick = onCheck) { Text("Check now") }
            }
        }
    }
}

@Composable
private fun ReleaseSummary(release: ReleaseInfo) {
    val uri = LocalUriHandler.current
    var showNotes by remember { mutableStateOf(false) }
    Text("New version: ${release.title}", style = MaterialTheme.typography.titleSmall)
    Text("Installed: ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
    if (release.notes.isNotBlank()) {
        TextButton(onClick = { showNotes = !showNotes }) { Text(if (showNotes) "Hide what's new" else "What's new") }
        if (showNotes) Text(release.notes.take(3_000), style = MaterialTheme.typography.bodySmall)
    }
    if (release.pageUrl.startsWith("https://github.com/")) {
        TextButton(onClick = { runCatching { uri.openUri(release.pageUrl) } }) { Text("View release on GitHub") }
    }
}

private fun sizeLabel(r: ReleaseInfo): String =
    if (r.apkSizeBytes > 0) " (%.1f MB)".format(r.apkSizeBytes / 1_048_576.0) else ""
