/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.tile

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the Tiles' keys on this phone only. Each key is encrypted with an AES key that lives in
 * the Android Keystore and can't be copied off the phone, and the file is left out of backups
 * (see res/xml in the GitHub build). Names are kept in the clear so Settings can list them.
 */
internal class TileKeyStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The saved Tiles' names, without touching the keys. */
    fun list(): List<SavedTile> = entries().map { SavedTile(it.optString("id"), it.optString("name")) }

    /** Saves [tiles], replacing any saved before. */
    fun save(tiles: List<AccountTile>) {
        val arr = JSONArray()
        tiles.forEach { t ->
            arr.put(JSONObject().put("id", t.id).put("name", t.name).put("key", Base64.getEncoder().encodeToString(seal(t.authKey))))
        }
        prefs.edit().putString(KEY_TILES, arr.toString()).apply()
    }

    /** The key for the Tile with [tileId] (as the Tile reports it), or null. */
    fun keyFor(tileId: String): AccountTile? {
        val entry = entries().firstOrNull { matches(it.optString("id"), tileId) } ?: return null
        val key = runCatching { unseal(Base64.getDecoder().decode(entry.optString("key"))) }.getOrNull() ?: return null
        return AccountTile(entry.optString("id"), entry.optString("name"), key)
    }

    fun clear() {
        prefs.edit().clear().apply()
        runCatching { keystore().deleteEntry(ALIAS) }
    }

    private fun entries(): List<JSONObject> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_TILES, "[]")!!)
        (0 until arr.length()).map { arr.getJSONObject(it) }
    }.getOrDefault(emptyList())

    private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun secretKey(): SecretKey {
        (keystore().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    /** IV (12 bytes) followed by the encrypted key. */
    private fun seal(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun unseal(sealed: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, sealed, 0, 12))
        return cipher.doFinal(sealed, 12, sealed.size - 12)
    }

    companion object {
        const val PREFS = "bluepulse_tile_keys"
        private const val KEY_TILES = "tiles"
        private const val ALIAS = "bluepulse_tile_keys"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        /**
         * Whether an account Tile ID and the ID a Tile reports over Bluetooth name the same Tile.
         * Both are hex; the Tile may send a few extra bytes after its ID.
         */
        fun matches(accountId: String, reportedId: String): Boolean {
            val a = accountId.trim().lowercase()
            val r = reportedId.trim().lowercase()
            return a.isNotEmpty() && r.isNotEmpty() && (a == r || r.startsWith(a))
        }
    }
}
