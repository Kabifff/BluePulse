/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * The Tile protocol details here are ported from node-tile by Lesley De Keyser
 * (https://github.com/lesleyxyz/node-tile), MIT License, Copyright (c) 2024 Lesley De Keyser.
 * Its full license text is in THIRD_PARTY_NOTICES.md at the top of this project.
 */
package com.stpaulmesh.bluepulse.tile

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Tile's "Tile Over the Air" (TOA) protocol, multi-endpoint (MEP) flavor, as far as ringing needs it.
 * Pure Kotlin, so it can be tested without a phone.
 *
 * Every packet goes to the MEP command characteristic, and every answer comes back as a
 * notification on the MEP response characteristic:
 * - Before a channel is open ("connectionless"): `00, clientId(4), prefix, data`. Answers start
 *   with `00` and either FF FF FF FF or our client ID.
 * - Inside the channel: `channelPrefix, prefix, data, MIC(4)`, where the MIC is HMAC-SHA256 keyed
 *   with the channel key over the counter, a 1, the payload length and the payload.
 */
class TileToa(private val random: SecureRandom = SecureRandom()) {

    enum class Kind { CONNECTIONLESS, BROADCAST, CHANNEL }

    /**
     * One answer from the Tile. [prefix] says what it answers (see the RSP_ constants), [data] is
     * the rest, and [clean] is [data] without its trailing MIC (connectionless answers have none).
     */
    class Response(val kind: Kind, val prefix: Int, val data: ByteArray, val clean: ByteArray)

    /** Identifies this app's requests before the channel opens: four random bytes. */
    val clientId: ByteArray = randomBytes(4)

    /** The app's random challenge for the Tile's owner check. */
    var randA: ByteArray = randomBytes(RAND_A_SIZE)
        private set

    var channelPrefix: Int = -1
        private set
    private var channelData = ByteArray(0)
    private var channelKey: ByteArray? = null
    private var nonceA = 0L

    /** The Tile's feature bits, from its READY answer. */
    var features: ByteArray? = null
        private set
    var maxPayloadSize: Int = 0
        private set

    fun newChallenge() {
        randA = randomBytes(RAND_A_SIZE)
    }

    /** A request before the channel is open. Only these four kinds may be sent that way. */
    fun connectionless(prefix: Int, data: ByteArray = ByteArray(0)): ByteArray {
        require(prefix in CONNECTIONLESS_PREFIXES) { "prefix $prefix can't be sent before the channel opens" }
        return byteArrayOf(0) + clientId + byteArrayOf(prefix.toByte()) + data
    }

    /** A request inside the open channel, with its MIC. Each call uses the next counter value. */
    fun inChannel(prefix: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val key = checkNotNull(channelKey) { "channel isn't open" }
        val payload = byteArrayOf(prefix.toByte()) + data
        nonceA++
        val mic = hmac(key, le64(nonceA), byteArrayOf(1), byteArrayOf(payload.size.toByte()), payload).copyOf(4)
        return byteArrayOf(channelPrefix.toByte()) + payload + mic
    }

    /** Reads one notification, or returns null if it's for another app (or not valid). */
    fun parse(raw: ByteArray): Response? {
        if (raw.isEmpty()) return null
        val first = raw[0].toInt() and 0xFF
        val kind = when {
            first == 0 && raw.size < 5 -> return null
            first == 1 -> Kind.BROADCAST
            first == 0 -> {
                val id = raw.copyOfRange(1, 5)
                if (id.all { it == 0xFF.toByte() } || id.contentEquals(clientId)) Kind.CONNECTIONLESS else return null
            }
            channelPrefix != -1 && first == channelPrefix -> Kind.CHANNEL
            else -> return null
        }
        val body = raw.copyOfRange(if (first == 0) 5 else 1, raw.size)
        if (body.isEmpty()) return null
        val data = body.copyOfRange(1, body.size)
        val clean = if (kind == Kind.CONNECTIONLESS) data else data.copyOf(maxOf(0, data.size - 4))
        return Response(kind, body[0].toInt() and 0xFF, data, clean)
    }

    /**
     * The Tile accepted the owner check and opened a channel: [openData] is the OPEN_CHANNEL
     * answer's data (its channel number, then channel data). The channel key is
     * HMAC-SHA256(Tile key, randA, channel data, channel number, client ID), first 16 bytes.
     */
    fun openChannel(openData: ByteArray, tileKey: ByteArray) {
        require(openData.isNotEmpty()) { "empty channel answer" }
        channelPrefix = openData[0].toInt() and 0xFF
        channelData = openData.copyOfRange(1, openData.size)
        channelKey = hmac(tileKey, randA, channelData, byteArrayOf(channelPrefix.toByte()), clientId).copyOf(16)
        nonceA = 0
    }

    /**
     * The READY answer (its MIC removed): the largest payload the Tile takes, then three feature
     * bytes, the Tile's 4-byte counter, and any more feature bytes.
     */
    fun onReady(clean: ByteArray) {
        if (clean.isEmpty()) return
        maxPayloadSize = clean[0].toInt() and 0xFF
        val nonceData = clean.copyOfRange(1, clean.size)
        features = if (nonceData.size >= 7) {
            nonceData.copyOfRange(0, 3) + nonceData.copyOfRange(7, nonceData.size)
        } else nonceData
    }

    /**
     * Whether the Tile has a feature. Feature bytes past the third are shifted by one, as in the
     * Tile app (the counter sits between them).
     */
    fun supports(feature: Feature): Boolean {
        val f = features ?: return false
        var byte = feature.byte
        if (byte > 2) byte++
        if (byte >= f.size) return false
        return (f[byte].toInt() shr feature.bit) and 1 == 1
    }

    enum class Feature(val byte: Int, val bit: Int) {
        TOFU(0, 0), TDT(0, 2), SONG(0, 3), PPM(0, 4), ADV_INT(0, 5),
        TKA(1, 1), TDG(1, 2), TCU(1, 4), TIME(1, 5), TMA(1, 7),
        TFC(2, 0), TPFS(2, 1), TRM(2, 5),
        TSD(3, 1)
    }

    private fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    companion object {
        const val RAND_A_SIZE = 14

        // Requests (first byte of the payload)
        const val CMD_OPEN_CHANNEL = 16
        const val CMD_TDI = 19
        const val CMD_AUTHENTICATE = 20
        const val CMD_READY = 18
        const val CMD_SONG = 5
        const val CMD_PPM = 6
        const val CMD_ADV_INT = 7
        const val CMD_TKA = 8
        const val CMD_TDG = 10
        const val CMD_TCU = 12
        const val CMD_TIME = 13
        const val CMD_TFC = 15
        val CONNECTIONLESS_PREFIXES = setOf(16, 19, 20, 21)

        // Answers
        const val RSP_READY = 1
        const val RSP_SONG = 7
        const val RSP_ADV_INT = 9
        const val RSP_TKA = 10
        const val RSP_TDG = 12
        const val RSP_TCU = 14
        const val RSP_OPEN_CHANNEL = 18
        const val RSP_CLOSE_CHANNEL = 19
        const val RSP_TDI = 20
        const val RSP_AUTHENTICATE = 21

        // Tile Data Information requests, and which bit of the first answer says each is there
        const val TDI_AVAILABLE = 1
        const val TDI_TILE_ID = 2
        const val TDI_BIT_TILE_ID = 0

        const val SONG_PLAY = 2
        const val SONG_PLAY_OK = 2
        /** Song 1 (the find tune) at volume 3, high. */
        val VOLUME_HIGH = byteArrayOf(1, 3)
        const val TDG_DATA_END = 1
        const val TDG_ERROR = 32
        const val TKA_CHECK = 3
        const val ERROR = 32

        /** Close reasons in a CLOSE_CHANNEL answer's first byte. */
        const val CLOSE_MIC_FAILURE = 1
        const val CLOSE_TKA_MISSING = 2

        /** The low-duty connection settings the Tile app asks for: 288–304 × 1.25 ms, latency 4, timeout 6 s. */
        val TCU_LOW_DUTY: ByteArray = le16(288) + le16(304) + le16(4) + le16(600)

        /** Tile counts time in seconds from 2016-01-01. */
        const val TILE_EPOCH_S = 1_451_606_400L

        /**
         * HMAC-SHA256 over the parts joined together and then cut or zero-padded to exactly 32
         * bytes, as the Tile firmware computes it.
         */
        fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
            val joined = ByteArray(32)
            var pos = 0
            for (p in parts) {
                val n = minOf(p.size, 32 - pos)
                if (n <= 0) break
                System.arraycopy(p, 0, joined, pos, n)
                pos += n
            }
            return Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(key, "HmacSHA256"))
                doFinal(joined)
            }
        }

        fun le64(v: Long): ByteArray = ByteArray(8) { i -> (v shr (8 * i)).toByte() }
        fun le16(v: Int): ByteArray = byteArrayOf(v.toByte(), (v shr 8).toByte())

        fun timePayload(nowMs: Long): ByteArray = byteArrayOf(3) + le64(nowMs / 1000 - TILE_EPOCH_S)

        fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }
    }
}
