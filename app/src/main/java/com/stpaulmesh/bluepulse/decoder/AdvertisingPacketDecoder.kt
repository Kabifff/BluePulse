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

class ParsedAdPacket(
    val flags: Int?,
    val serviceUuids: List<String>,
    val serviceDataUuids: List<String>,
    /** Service data payloads keyed by 16-bit UUID ("FEAA"), payload excludes the UUID itself. */
    val serviceData: Map<String, ByteArray>,
    val localName: String?,
    val manufacturerId: Int?,
    /** Manufacturer payload after the 2-byte company ID. */
    val manufacturerData: ByteArray?,
    val manufacturerDataHex: String?,
    val txPowerLevel: Int?,
    val appearance: Int?,
    val rawHex: String,
    /** Every manufacturer field, company ID first. Govee sends an iBeacon's next to its own, so the one above isn't always the one wanted. */
    val manufacturerFields: List<Pair<Int, ByteArray>> = emptyList()
) {
    val allServiceUuids: List<String> get() = (serviceUuids + serviceDataUuids).distinct()
}

class AdvertisingPacketDecoder {

    fun decode(bytes: ByteArray): ParsedAdPacket {
        val rawHex = bytes.toHex()
        var flags: Int? = null
        var manufacturerId: Int? = null
        var manufacturerData: ByteArray? = null
        var txPower: Int? = null
        var localName: String? = null
        var appearance: Int? = null
        val serviceUuids = mutableListOf<String>()
        val serviceDataUuids = mutableListOf<String>()
        val serviceData = linkedMapOf<String, ByteArray>()
        val manufacturerFields = mutableListOf<Pair<Int, ByteArray>>()

        var index = 0
        while (index < bytes.size) {
            val length = bytes[index].toInt() and 0xFF
            if (length == 0) break
            if (index + length >= bytes.size) break

            val type = bytes[index + 1].toInt() and 0xFF
            val dataStart = index + 2
            val dataLength = length - 1

            when (type) {
                0x01 -> {
                    if (dataLength > 0) flags = bytes[dataStart].toInt() and 0xFF
                }
                0x0A -> {
                    if (dataLength > 0) txPower = bytes[dataStart].toInt()
                }
                0x19 -> {
                    if (dataLength >= 2) appearance = u16le(bytes, dataStart)
                }
                0x08, 0x09 -> {
                    if (dataLength > 0) {
                        localName = String(bytes.copyOfRange(dataStart, dataStart + dataLength), Charsets.UTF_8)
                    }
                }
                0xFF -> {
                    if (dataLength >= 2) {
                        val company = u16le(bytes, dataStart)
                        val data = bytes.copyOfRange(dataStart + 2, dataStart + dataLength)
                        manufacturerId = company
                        manufacturerData = data
                        manufacturerFields.add(company to data)
                    }
                }
                0x02, 0x03 -> {
                    var p = dataStart
                    while (p < dataStart + dataLength - 1) {
                        serviceUuids.add(uuid16(bytes[p + 1], bytes[p]))
                        p += 2
                    }
                }
                0x06, 0x07 -> {
                    var p = dataStart
                    while (p + 16 <= dataStart + dataLength) {
                        serviceUuids.add(uuid128(bytes.copyOfRange(p, p + 16)))
                        p += 16
                    }
                }
                0x16 -> {
                    if (dataLength >= 2) {
                        serviceDataUuids.add(uuid16(bytes[dataStart + 1], bytes[dataStart]))
                        val key = byteArrayOf(bytes[dataStart + 1], bytes[dataStart]).toHex()
                        serviceData[key] = bytes.copyOfRange(dataStart + 2, dataStart + dataLength)
                    }
                }
            }
            index += length + 1
        }

        return ParsedAdPacket(
            flags = flags,
            serviceUuids = serviceUuids,
            serviceDataUuids = serviceDataUuids,
            serviceData = serviceData,
            localName = localName,
            manufacturerId = manufacturerId,
            manufacturerData = manufacturerData,
            manufacturerDataHex = manufacturerData?.toHex(),
            txPowerLevel = txPower,
            appearance = appearance,
            rawHex = rawHex,
            manufacturerFields = manufacturerFields
        )
    }

    private fun u16le(b: ByteArray, i: Int) = ((b[i + 1].toInt() and 0xFF) shl 8) or (b[i].toInt() and 0xFF)

    private fun uuid16(high: Byte, low: Byte): String =
        "0000${byteArrayOf(high, low).toHex()}-0000-1000-8000-00805F9B34FB"

    /** 128-bit UUIDs are sent little-endian, so reverse before formatting. */
    private fun uuid128(littleEndian: ByteArray): String = formatUuid(littleEndian.reversedArray())
}

/** Formats 16 big-endian bytes as a standard UUID string. */
fun formatUuid(bigEndian: ByteArray): String {
    val h = bigEndian.toHex()
    return "${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20, 32)}"
}

private const val HEX_DIGITS = "0123456789ABCDEF"

/** Every packet heard goes through this, so it doesn't use String.format, which is many times slower. */
fun ByteArray.toHex(): String {
    val out = CharArray(size * 2)
    forEachIndexed { i, b ->
        val v = b.toInt() and 0xFF
        out[i * 2] = HEX_DIGITS[v shr 4]
        out[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
    }
    return String(out)
}

/** Parses "0A FF 12" / "0aff12" style input. Returns null if it is not valid hex. */
fun String.hexToBytesOrNull(): ByteArray? {
    val clean = filterNot { it.isWhitespace() || it == ':' || it == '-' }.removePrefix("0x")
    // Checked here because toInt(16) also takes signs: "+1" would pass for a byte.
    if (clean.isEmpty() || clean.length % 2 != 0 || clean.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return null
    return ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}
