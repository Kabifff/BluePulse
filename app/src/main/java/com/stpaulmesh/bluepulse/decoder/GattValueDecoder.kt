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

import kotlin.math.pow

enum class ValueFormat(val label: String) { AUTO("Auto"), HEX("Hex"), TEXT("Text"), NUMBER("Number") }

/** Turns raw characteristic values into readable text, including standard Bluetooth profiles. */
object GattValueDecoder {

    private val STRING_CHARS = setOf("2A00", "2A24", "2A25", "2A26", "2A27", "2A28", "2A29")
    private val BODY_LOCATIONS = listOf("Other", "Chest", "Wrist", "Finger", "Hand", "Ear lobe", "Foot")
    private val APPEARANCE = mapOf(
        0 to "Unknown", 1 to "Phone", 2 to "Computer", 3 to "Watch", 4 to "Clock", 5 to "Display",
        6 to "Remote control", 7 to "Eyeglasses", 8 to "Tag", 9 to "Keyring", 10 to "Media player",
        11 to "Barcode scanner", 12 to "Thermometer", 13 to "Heart rate sensor", 14 to "Blood pressure monitor",
        15 to "HID (keyboard / mouse / gamepad)", 16 to "Glucose meter", 17 to "Running/walking sensor",
        18 to "Cycling sensor", 49 to "Pulse oximeter", 50 to "Weight scale", 81 to "Outdoor sports device"
    )

    /** "2A19" style short ID for standard 16-bit UUIDs, otherwise the full uppercase UUID. */
    fun shortId(uuid: String): String {
        val u = uuid.uppercase()
        return if (u.length == 36 && u.startsWith("0000") && u.endsWith("-0000-1000-8000-00805F9B34FB")) u.substring(4, 8) else u
    }

    fun appearanceName(value: Int): String = APPEARANCE[value shr 6] ?: "Category ${value shr 6}"

    /** Standard-profile decoding, or null if the characteristic isn't one we understand. */
    fun decodeKnown(uuid: String, v: ByteArray): String? {
        if (v.isEmpty()) return null
        return when (shortId(uuid)) {
            in STRING_CHARS -> String(v, Charsets.UTF_8).trimEnd('\u0000')
            "2A19" -> "${v[0].toInt() and 0xFF}%"
            "2A07" -> "${v[0].toInt()} dBm"
            "2A01" -> if (v.size >= 2) appearanceName(u16(v, 0)) else null
            "2A38" -> BODY_LOCATIONS.getOrElse(v[0].toInt() and 0xFF) { "Unknown" }
            "2A37" -> heartRate(v)
            "2A1C" -> temperatureMeasurement(v)
            "2A6E" -> if (v.size >= 2) "%.2f °C".format(s16(v, 0) / 100.0) else null
            "2A6F" -> if (v.size >= 2) "%.2f %%".format(u16(v, 0) / 100.0) else null
            "2A6D" -> if (v.size >= 4) "%.1f hPa".format(u32(v, 0) / 1000.0) else null
            "2A50" -> if (v.size >= 7) "Vendor 0x%04X (source %d), product 0x%04X, version 0x%04X"
                .format(u16(v, 1), v[0].toInt() and 0xFF, u16(v, 3), u16(v, 5)) else null
            else -> null
        }
    }

    fun format(uuid: String, v: ByteArray, format: ValueFormat): String {
        if (v.isEmpty()) return "(empty)"
        return when (format) {
            ValueFormat.HEX -> v.toHex().chunked(2).joinToString(" ")
            ValueFormat.TEXT -> String(v, Charsets.UTF_8)
            ValueFormat.NUMBER -> numbers(v)
            ValueFormat.AUTO -> {
                val known = decodeKnown(uuid, v)
                val hex = v.toHex()
                when {
                    known != null -> "$known  [$hex]"
                    v.all { it in 0x20..0x7E } -> "\"${String(v, Charsets.US_ASCII)}\"  [$hex]"
                    else -> hex
                }
            }
        }
    }

    private fun numbers(v: ByteArray): String = when (v.size) {
        1 -> "uint8 ${v[0].toInt() and 0xFF}, int8 ${v[0].toInt()}"
        2 -> "uint16 ${u16(v, 0)}, int16 ${s16(v, 0)}"
        4 -> "uint32 ${u32(v, 0)}, int32 ${u32(v, 0).toInt()}, float ${java.lang.Float.intBitsToFloat(u32(v, 0).toInt())}"
        else -> v.joinToString(" ") { (it.toInt() and 0xFF).toString() }
    }

    private fun heartRate(v: ByteArray): String {
        val flags = v[0].toInt() and 0xFF
        val wide = flags and 0x01 != 0
        if (v.size < if (wide) 3 else 2) return "?"
        val bpm = if (wide) u16(v, 1) else v[1].toInt() and 0xFF
        val contact = when ((flags shr 1) and 0x03) {
            2 -> ", no skin contact"
            3 -> ", skin contact"
            else -> ""
        }
        var i = if (wide) 3 else 2
        var extra = ""
        if (flags and 0x08 != 0 && v.size >= i + 2) {
            extra += ", ${u16(v, i)} kJ"
            i += 2
        }
        if (flags and 0x10 != 0 && v.size >= i + 2) {
            val rr = mutableListOf<String>()
            while (i + 1 < v.size) {
                rr.add("%.0f ms".format(u16(v, i) / 1024.0 * 1000))
                i += 2
            }
            extra += ", RR ${rr.joinToString("/")}"
        }
        return "$bpm bpm$contact$extra"
    }

    private fun temperatureMeasurement(v: ByteArray): String? {
        if (v.size < 5) return null
        val fahrenheit = v[0].toInt() and 0x01 != 0
        val value = ieee11073Float(v, 1) ?: return "invalid"
        return "%.2f %s".format(value, if (fahrenheit) "°F" else "°C")
    }

    /** IEEE-11073 32-bit FLOAT: 24-bit signed mantissa, 8-bit signed exponent (little-endian). */
    fun ieee11073Float(v: ByteArray, i: Int): Double? {
        val raw = u32(v, i).toInt()
        var mantissa = raw and 0x00FFFFFF
        if (mantissa == 0x007FFFFF || mantissa == 0x00800000 || mantissa == 0x007FFFFE) return null
        if (mantissa and 0x00800000 != 0) mantissa -= 0x01000000
        val exponent = (raw shr 24).toByte().toInt()
        return mantissa * 10.0.pow(exponent)
    }

    private fun u16(v: ByteArray, i: Int) = ((v[i + 1].toInt() and 0xFF) shl 8) or (v[i].toInt() and 0xFF)
    private fun s16(v: ByteArray, i: Int) = u16(v, i).toShort().toInt()
    private fun u32(v: ByteArray, i: Int): Long =
        (v[i].toLong() and 0xFF) or ((v[i + 1].toLong() and 0xFF) shl 8) or
            ((v[i + 2].toLong() and 0xFF) shl 16) or ((v[i + 3].toLong() and 0xFF) shl 24)
}
