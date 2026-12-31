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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.BuildConfig
import com.stpaulmesh.bluepulse.update.ReleaseInfo
import com.stpaulmesh.bluepulse.update.UpdateState

/** Settings card for the opt-in GitHub updater (GitHub build only). */
@Composable
fun UpdatesCard(
    enabled: Boolean,
    state: UpdateState,
    onEnabled: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Updates", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
            Row(Modifier.switchRow(enabled, onEnabled), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Updates from GitHub")
                    Text(
                        "Off by default. When on, Blue Pulse checks GitHub Releases once a day and when you tap " +
                            "Check now. Nothing is downloaded or installed until you tap it, and Android asks you to confirm.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(checked = enabled, onCheckedChange = null)
            }
            if (!enabled) {
                Text("Installed: ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
                return@Column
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
                TextButton(onClick = onCheck) { Text("Check now") }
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
