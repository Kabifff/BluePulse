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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.stpaulmesh.bluepulse.tile.TileAccountState

/**
 * Settings card (GitHub build): sign in to Tile once so Blue Pulse can ring your own Tiles.
 * The password goes to Tile only and isn't kept; the keys stay on this phone.
 */
@Composable
fun TileAccountCard(
    state: TileAccountState,
    onSignIn: (email: String, password: String) -> Unit,
    onSignOut: () -> Unit
) {
    var signingIn by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    // Close the sign-in box once the keys are saved.
    LaunchedEffect(state.signedIn) { if (state.signedIn) signingIn = false }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Ring your Tiles", style = MaterialTheme.typography.titleMedium, modifier = Modifier.asHeading())
            if (state.signedIn) {
                Text(
                    "Keys saved on this phone for: " + state.tiles.joinToString(", ") { it.name } +
                        ". Tap Ring on a Tile under My trackers.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(onClick = { confirmSignOut = true }) { Text("Sign out and delete the keys") }
            } else {
                Text(
                    "Optional. Sign in to your Tile account once, and Blue Pulse can ring your own Tiles over " +
                        "Bluetooth without the Tile app.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(onClick = { signingIn = true }) { Text("Sign in to Tile…") }
            }
            Text(
                "Your password goes only to Tile and isn't saved. Each Tile's key is kept encrypted on this phone, " +
                    "and left out of backups. Tile has no public interface for this, so it may stop working if Tile changes theirs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (signingIn) {
        var email by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!state.busy) signingIn = false },
            title = { Text("Sign in to Tile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Use the email and password of your Tile account. Blue Pulse fetches your Tiles' keys " +
                            "and then forgets the password. Accounts that sign in with a code only won't work.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it.take(120) },
                        label = { Text("Email") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it.take(200) },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (state.busy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.padding(4.dp))
                            Text("Signing in…")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !state.busy && email.isNotBlank() && password.isNotEmpty(), onClick = {
                    onSignIn(email, password)
                    password = ""
                }) { Text("Sign in") }
            },
            dismissButton = { TextButton(enabled = !state.busy, onClick = { signingIn = false }) { Text("Cancel") } }
        )
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out of Tile?") },
            text = { Text("The saved Tile keys are deleted from this phone. You can still ring your Tiles from the Tile app.") },
            confirmButton = { TextButton(onClick = { onSignOut(); confirmSignOut = false }) { Text("Sign out") } },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } }
        )
    }
}
