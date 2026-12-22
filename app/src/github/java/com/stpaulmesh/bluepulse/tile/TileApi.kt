/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * The Tile account requests follow node-tile by Lesley De Keyser
 * (https://github.com/lesleyxyz/node-tile), MIT License, Copyright (c) 2024 Lesley De Keyser.
 * Its full license text is in THIRD_PARTY_NOTICES.md at the top of this project.
 */
package com.stpaulmesh.bluepulse.tile

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

/** A Tile in the user's account: its ID and the key that lets its owner talk to it. */
class AccountTile(val id: String, val name: String, val authKey: ByteArray)

class TileApiException(message: String) : IOException(message)

/**
 * Tile's account service, as the Tile app uses it (Tile has no public interface). Two requests:
 * sign in with email and password, then list the account's Tiles with their keys.
 */
object TileApi {
    private const val BASE = "https://production.tile-api.com/api/v1"
    private const val CLIENT_UUID = "26726553-703b-3998-9f0e-c5f256caaf6d"

    /** Signs in and returns the account's Tiles. The password is only sent, never kept. */
    fun fetchTiles(email: String, password: String): List<AccountTile> {
        val cookie = signIn(email, password)
        val body = request("$BASE/users/groups?last_modified_timestamp=0", cookie = cookie)
        return parseTiles(body)
    }

    private fun signIn(email: String, password: String): String {
        val form = "email=" + URLEncoder.encode(email.trim(), "UTF-8") + "&password=" + URLEncoder.encode(password, "UTF-8")
        val conn = open("$BASE/clients/$CLIENT_UUID/sessions")
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            val body = readBody(conn)
            checkResult(body)
            val cookies = conn.headerFields.entries
                .filter { it.key?.equals("Set-Cookie", ignoreCase = true) == true }
                .flatMap { it.value }
                .map { it.substringBefore(';').trim() }
                .filter { it.isNotEmpty() }
            if (cookies.isEmpty()) throw TileApiException("Tile didn't start a session. Try again later.")
            return cookies.joinToString("; ")
        } finally {
            conn.disconnect()
        }
    }

    private fun request(url: String, cookie: String): String {
        val conn = open(url)
        try {
            conn.setRequestProperty("Cookie", cookie)
            val body = readBody(conn)
            checkResult(body)
            return body
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 20_000
        instanceFollowRedirects = false
        setRequestProperty("User-Agent", "Tile/android/2.109.0/4485 (Unknown; Android11)")
        setRequestProperty("tile_app_id", "android-tile-production")
        setRequestProperty("tile_app_version", "2.109.0.4485")
        setRequestProperty("tile_client_uuid", CLIENT_UUID)
        setRequestProperty("tile_request_timestamp", System.currentTimeMillis().toString())
    }

    private fun readBody(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (text.isBlank()) throw TileApiException("Tile's server answered $code with nothing.")
        return text
    }

    /** Tile answers with result_code 0 for success; anything else carries a message. */
    fun checkResult(body: String) {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: throw TileApiException("Tile's server sent something unexpected.")
        val code = root.optInt("result_code", -1)
        if (code == 0) return
        val message = root.optJSONObject("result")?.optString("message").orEmpty()
        throw TileApiException(
            when {
                message.contains("credential", ignoreCase = true) -> "Tile says the email or password is wrong."
                message.isNotEmpty() -> "Tile said: $message"
                else -> "Tile refused the request (code $code)."
            }
        )
    }

    /** The Tiles in a users/groups answer: nodes of type TILE that carry a key. */
    fun parseTiles(body: String): List<AccountTile> {
        val nodes = JSONObject(body).optJSONObject("result")?.optJSONObject("nodes") ?: return emptyList()
        return nodes.keys().asSequence().mapNotNull { id ->
            val node = nodes.optJSONObject(id) ?: return@mapNotNull null
            if (node.optString("node_type") != "TILE") return@mapNotNull null
            val key = node.optString("auth_key").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val bytes = runCatching { Base64.getDecoder().decode(key) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            AccountTile(id, node.optString("name").ifEmpty { "Tile" }, bytes)
        }.toList()
    }
}
