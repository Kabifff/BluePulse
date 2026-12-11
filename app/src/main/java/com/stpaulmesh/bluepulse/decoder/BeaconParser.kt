/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.decoder

/** Decoded beacon frames: iBeacon, AltBeacon and the three common Eddystone frames. */
sealed class BeaconInfo(val kind: String) {
    data class IBeacon(val uuid: String, val major: Int, val minor: Int, val measuredPower: Int) : BeaconInfo("iBeacon")
    data class AltBeacon(val beaconId: String, val referenceRssi: Int, val companyId: Int) : BeaconInfo("AltBeacon")
    data class EddystoneUid(val namespace: String, val instance: String, val txPowerAt0m: Int) : BeaconInfo("Eddystone-UID")
    data class EddystoneUrl(val url: String, val txPowerAt0m: Int) : BeaconInfo("Eddystone-URL")
    data class EddystoneTlm(
        val batteryMillivolts: Int?,
        val temperatureC: Double?,
        val advertisementCount: Long,
        val uptimeSeconds: Double
    ) : BeaconInfo("Eddystone-TLM")

    fun summary(): List<Pair<String, String>> = when (this) {
        is IBeacon -> listOf("UUID" to uuid, "Major" to "$major", "Minor" to "$minor", "Power at 1 m" to "$measuredPower dBm")
        is AltBeacon -> listOf("Beacon ID" to beaconId, "Reference RSSI" to "$referenceRssi dBm", "Company" to "0x%04X".format(companyId))
        is EddystoneUid -> listOf("Namespace" to namespace, "Instance" to instance, "Tx power at 0 m" to "$txPowerAt0m dBm")
        is EddystoneUrl -> listOf("URL" to url, "Tx power at 0 m" to "$txPowerAt0m dBm")
        is EddystoneTlm -> listOf(
            "Battery" to (batteryMillivolts?.let { "%.2f V".format(it / 1000.0) } ?: "n/a"),
            "Temperature" to (temperatureC?.let { "%.1f °C".format(it) } ?: "n/a"),
            "Packets sent" to "$advertisementCount",
            "Uptime" to formatUptime(uptimeSeconds)
        )
    }
}

object BeaconParser {
    private val URL_SCHEMES = arrayOf("http://www.", "https://www.", "http://", "https://")
    private val URL_EXPANSIONS = arrayOf(
        ".com/", ".org/", ".edu/", ".net/", ".info/", ".biz/", ".gov/",
        ".com", ".org", ".edu", ".net", ".info", ".biz", ".gov"
    )

    fun parse(p: ParsedAdPacket): BeaconInfo? {
        val m = p.manufacturerData
        val company = p.manufacturerId
        if (m != null && company != null) {
            if (company == 0x004C && m.size >= 23 && m[0] == 0x02.toByte() && m[1] == 0x15.toByte()) {
                return BeaconInfo.IBeacon(
                    uuid = formatUuid(m.copyOfRange(2, 18)),
                    major = u16be(m, 18),
                    minor = u16be(m, 20),
                    measuredPower = m[22].toInt()
                )
            }
            if (m.size >= 24 && m[0] == 0xBE.toByte() && m[1] == 0xAC.toByte()) {
                return BeaconInfo.AltBeacon(
                    beaconId = m.copyOfRange(2, 22).toHex(),
                    referenceRssi = m[22].toInt(),
                    companyId = company
                )
            }
        }
        val e = p.serviceData["FEAA"] ?: return null
        if (e.isEmpty()) return null
        return when (e[0].toInt() and 0xFF) {
            0x00 -> if (e.size >= 18) BeaconInfo.EddystoneUid(
                namespace = e.copyOfRange(2, 12).toHex(),
                instance = e.copyOfRange(12, 18).toHex(),
                txPowerAt0m = e[1].toInt()
            ) else null
            0x10 -> if (e.size >= 3) BeaconInfo.EddystoneUrl(decodeUrl(e), e[1].toInt()) else null
            0x20 -> if (e.size >= 14) {
                val mv = u16be(e, 2)
                val rawTemp = ((e[4].toInt() shl 8) or (e[5].toInt() and 0xFF)).toShort().toInt()
                BeaconInfo.EddystoneTlm(
                    batteryMillivolts = mv.takeIf { it != 0 },
                    temperatureC = if (rawTemp == 0x8000.toShort().toInt()) null else rawTemp / 256.0,
                    advertisementCount = u32be(e, 6),
                    uptimeSeconds = u32be(e, 10) / 10.0
                )
            } else null
            else -> null
        }
    }

    private fun decodeUrl(e: ByteArray): String {
        val scheme = URL_SCHEMES.getOrElse(e[2].toInt() and 0xFF) { "" }
        val sb = StringBuilder(scheme)
        for (i in 3 until e.size) {
            val c = e[i].toInt() and 0xFF
            if (c < URL_EXPANSIONS.size) sb.append(URL_EXPANSIONS[c]) else if (c in 0x21..0x7E) sb.append(c.toChar())
        }
        return sb.toString()
    }

    /** Encodes a URL for an Eddystone-URL frame. Returns null if it can't fit (17 bytes max). */
    fun encodeUrl(url: String): ByteArray? {
        val schemeIndex = URL_SCHEMES.indices.firstOrNull { url.startsWith(URL_SCHEMES[it]) } ?: return null
        var rest = url.removePrefix(URL_SCHEMES[schemeIndex])
        val out = mutableListOf(schemeIndex.toByte())
        while (rest.isNotEmpty()) {
            val exp = URL_EXPANSIONS.indices.firstOrNull { rest.startsWith(URL_EXPANSIONS[it]) }
            if (exp != null) {
                out.add(exp.toByte())
                rest = rest.removePrefix(URL_EXPANSIONS[exp])
            } else {
                val c = rest[0]
                if (c.code !in 0x21..0x7E) return null
                out.add(c.code.toByte())
                rest = rest.substring(1)
            }
        }
        return if (out.size - 1 <= 17) out.toByteArray() else null
    }

    private fun u16be(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
    private fun u32be(b: ByteArray, i: Int): Long =
        ((b[i].toLong() and 0xFF) shl 24) or ((b[i + 1].toLong() and 0xFF) shl 16) or
            ((b[i + 2].toLong() and 0xFF) shl 8) or (b[i + 3].toLong() and 0xFF)
}

fun formatUptime(seconds: Double): String {
    val s = seconds.toLong()
    val d = s / 86_400
    val h = (s % 86_400) / 3_600
    val m = (s % 3_600) / 60
    return if (d > 0) "${d}d ${h}h ${m}m" else if (h > 0) "${h}h ${m}m" else "${m}m ${s % 60}s"
}
