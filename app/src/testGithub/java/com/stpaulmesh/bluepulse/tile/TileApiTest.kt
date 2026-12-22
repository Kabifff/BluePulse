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

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

// Robolectric for org.json, which the plain JVM only has as stubs.
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class TileApiTest {
    private val groups = """
        {"version":1,"result_code":0,"result":{"nodes":{
          "a1b2c3d4e5f60718":{"node_type":"TILE","name":"Wallet","auth_key":"AAECAwQFBgcICQoLDA0ODw==","product_code":"SLIM","firmware":{"expected_tdt_cmd_config":null}},
          "0f1e2d3c4b5a6978":{"node_type":"TILE","name":"","auth_key":"EBESExQVFhcYGRobHB0eHw=="},
          "group-1":{"node_type":"GROUP","name":"Family"},
          "deadbeefdeadbeef":{"node_type":"TILE","name":"No key"}
        }}}
    """.trimIndent()

    @Test
    fun readsTheTilesAndTheirKeys() {
        val tiles = TileApi.parseTiles(groups).associateBy { it.id }
        assertEquals(setOf("a1b2c3d4e5f60718", "0f1e2d3c4b5a6978"), tiles.keys)
        assertEquals("Wallet", tiles["a1b2c3d4e5f60718"]!!.name)
        assertArrayEquals(ByteArray(16) { it.toByte() }, tiles["a1b2c3d4e5f60718"]!!.authKey)
        assertEquals("Tile", tiles["0f1e2d3c4b5a6978"]!!.name)
    }

    @Test
    fun wrongPasswordSaysSo() {
        try {
            TileApi.checkResult("""{"result_code":1,"result":{"message":"Invalid credentials"}}""")
            fail()
        } catch (e: TileApiException) {
            assertEquals("Tile says the email or password is wrong.", e.message)
        }
        TileApi.checkResult("""{"result_code":0,"result":{}}""") // no exception
    }

    @Test
    fun reportedIdsMatchAccountIds() {
        assertTrue(TileKeyStore.matches("a1b2c3d4e5f60718", "A1B2C3D4E5F60718"))
        assertTrue(TileKeyStore.matches("a1b2c3d4e5f60718", "a1b2c3d4e5f60718deadbeef")) // extra bytes after the ID
        assertFalse(TileKeyStore.matches("a1b2c3d4e5f60718", "0f1e2d3c4b5a6978"))
        assertFalse(TileKeyStore.matches("", "a1b2"))
    }
}
