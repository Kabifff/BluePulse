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

import com.stpaulmesh.bluepulse.decoder.SensorValue.Companion.CELSIUS
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Reads the values that home sensors put in their advertisements: BTHome v2, RuuviTag and Ruuvi Air, Govee
 * thermometers, and Xiaomi thermometers and plant sensors (with Xiaomi's own firmware or the ATC / pvvx one).
 *
 * Packets come from anyone in radio range, so every length is checked, and values that mean "no reading" or
 * can't be real are left out rather than shown.
 */
object SensorParser {

    /** [name] is the device's name, which may have come in an earlier packet; [address] is its MAC. */
    fun parse(p: ParsedAdPacket, name: String?, address: String): SensorReading? {
        p.serviceData["FCD2"]?.let { d -> bthome(d)?.let { return it } }
        p.serviceData["181A"]?.let { d -> customFirmware(d, address)?.let { return it } }
        p.serviceData["FE95"]?.let { d -> xiaomi(d, address)?.let { return it } }
        for ((company, data) in p.manufacturerFields) {
            val reading = when (company) {
                0x0499 -> ruuvi(data)
                0xEC88, 0x0001, 0x8801 -> govee(company, data, name)
                else -> null
            }
            if (reading != null) return reading
        }
        return null
    }

    // ---------------------------------------------------------------- BTHome v2, https://bthome.io/format

    private class Obj(val label: String, val size: Int, val factor: Double = 1.0, val unit: String = "", val decimals: Int = 0, val signed: Boolean = false)

    private val BTHOME_NUMBERS: Map<Int, Obj> = mapOf(
        0x01 to Obj("Battery", 1, unit = "%"),
        0x02 to Obj("Temperature", 2, 0.01, CELSIUS, 1, signed = true),
        0x03 to Obj("Humidity", 2, 0.01, "%", 1),
        0x04 to Obj("Pressure", 3, 0.01, "hPa", 1),
        0x05 to Obj("Light", 3, 0.01, "lx", 0),
        0x06 to Obj("Weight", 2, 0.01, "kg", 2),
        0x07 to Obj("Weight", 2, 0.01, "lb", 2),
        0x08 to Obj("Dew point", 2, 0.01, CELSIUS, 1, signed = true),
        0x09 to Obj("Count", 1),
        0x0A to Obj("Energy", 3, 0.001, "kWh", 3),
        0x0B to Obj("Power", 3, 0.01, "W", 2),
        0x0C to Obj("Voltage", 2, 0.001, "V", 3),
        0x0D to Obj("PM2.5", 2, unit = "µg/m³"),
        0x0E to Obj("PM10", 2, unit = "µg/m³"),
        0x12 to Obj("CO₂", 2, unit = "ppm"),
        0x13 to Obj("VOC", 2, unit = "µg/m³"),
        0x14 to Obj("Moisture", 2, 0.01, "%", 1),
        0x2E to Obj("Humidity", 1, unit = "%"),
        0x2F to Obj("Moisture", 1, unit = "%"),
        0x3D to Obj("Count", 2),
        0x3E to Obj("Count", 4),
        0x3F to Obj("Rotation", 2, 0.1, "°", 1, signed = true),
        0x40 to Obj("Distance", 2, unit = "mm"),
        0x41 to Obj("Distance", 2, 0.1, "m", 1),
        0x42 to Obj("Duration", 3, 0.001, "s", 1),
        0x43 to Obj("Current", 2, 0.001, "A", 3),
        0x44 to Obj("Speed", 2, 0.01, "m/s", 2),
        0x45 to Obj("Temperature", 2, 0.1, CELSIUS, 1, signed = true),
        0x46 to Obj("UV index", 1, 0.1, decimals = 1),
        0x47 to Obj("Volume", 2, 0.1, "L", 1),
        0x48 to Obj("Volume", 2, unit = "mL"),
        0x49 to Obj("Flow", 2, 0.001, "m³/h", 3),
        0x4A to Obj("Voltage", 2, 0.1, "V", 1),
        0x4B to Obj("Gas", 3, 0.001, "m³", 3),
        0x4C to Obj("Gas", 4, 0.001, "m³", 3),
        0x4D to Obj("Energy", 4, 0.001, "kWh", 3),
        0x4E to Obj("Volume", 4, 0.001, "L", 1),
        0x4F to Obj("Water", 4, 0.001, "L", 1),
        0x51 to Obj("Acceleration", 2, 0.001, "m/s²", 2),
        0x52 to Obj("Turning speed", 2, 0.001, "°/s", 2),
        0x55 to Obj("Stored volume", 4, 0.001, "L", 1),
        0x56 to Obj("Conductivity", 2, unit = "µS/cm"),
        0x57 to Obj("Temperature", 1, unit = CELSIUS, decimals = 1, signed = true),
        0x58 to Obj("Temperature", 1, 0.35, CELSIUS, 1, signed = true),
        0x59 to Obj("Count", 1, signed = true),
        0x5A to Obj("Count", 2, signed = true),
        0x5B to Obj("Count", 4, signed = true),
        0x5C to Obj("Power", 4, 0.01, "W", 2, signed = true),
        0x5D to Obj("Current", 2, 0.001, "A", 3, signed = true),
        0x5E to Obj("Direction", 2, 0.01, "°", 0),
        0x5F to Obj("Rain", 2, 0.1, "mm", 1),
        0x60 to Obj("Channel", 1),
        0x61 to Obj("Rotation speed", 2, unit = "rpm"),
        0x62 to Obj("Speed", 4, 0.000001, "m/s", 2, signed = true),
        0x63 to Obj("Acceleration", 4, 0.000001, "m/s²", 2, signed = true),
        0x64 to Obj("Light level", 1),
        0x66 to Obj("Frequency", 2, 0.01, "Hz", 2),
        0x67 to Obj("Progress", 1, unit = "%")
    )

    /** Yes/no states: the label, then the words for 0 and 1. */
    private val BTHOME_STATES: Map<Int, Triple<String, String, String>> = mapOf(
        0x0F to Triple("State", "Off", "On"),
        0x10 to Triple("Power state", "Off", "On"),
        0x11 to Triple("Opening", "Closed", "Open"),
        0x15 to Triple("Battery state", "Normal", "Low"),
        0x16 to Triple("Charging", "No", "Yes"),
        0x17 to Triple("Carbon monoxide", "Not detected", "Detected"),
        0x18 to Triple("Cold", "Normal", "Cold"),
        0x19 to Triple("Connection", "Disconnected", "Connected"),
        0x1A to Triple("Door", "Closed", "Open"),
        0x1B to Triple("Garage door", "Closed", "Open"),
        0x1C to Triple("Gas alarm", "Clear", "Detected"),
        0x1D to Triple("Heat", "Normal", "Hot"),
        0x1E to Triple("Light state", "No light", "Light detected"),
        0x1F to Triple("Lock", "Locked", "Unlocked"),
        0x20 to Triple("Moisture state", "Dry", "Wet"),
        0x21 to Triple("Motion", "Clear", "Detected"),
        0x22 to Triple("Moving", "No", "Yes"),
        0x23 to Triple("Occupancy", "Clear", "Detected"),
        0x24 to Triple("Plug", "Unplugged", "Plugged in"),
        0x25 to Triple("Presence", "Away", "Home"),
        0x26 to Triple("Problem", "None", "Problem"),
        0x27 to Triple("Running", "No", "Yes"),
        0x28 to Triple("Safety", "Unsafe", "Safe"),
        0x29 to Triple("Smoke", "Clear", "Detected"),
        0x2A to Triple("Sound", "Clear", "Detected"),
        0x2B to Triple("Tamper", "Off", "On"),
        0x2C to Triple("Vibration", "Clear", "Detected"),
        0x2D to Triple("Window", "Closed", "Open")
    )

    private val BUTTON_EVENTS = mapOf(
        0x01 to "Pressed", 0x02 to "Pressed twice", 0x03 to "Pressed three times", 0x04 to "Long press",
        0x05 to "Long double press", 0x06 to "Long triple press", 0x80 to "Held", 0x81 to "Released"
    )

    /** Sent for the receiver, not the reader: packet and device IDs, time, firmware, settings revision. Sizes in bytes. */
    private val BTHOME_SKIPPED = mapOf(0x00 to 1, 0x50 to 4, 0x65 to 1, 0xF0 to 2, 0xF1 to 4, 0xF2 to 3)

    private fun bthome(d: ByteArray): SensorReading? {
        if (d.isEmpty() || u8(d, 0) shr 5 != 2) return null
        if (u8(d, 0) and 0x01 != 0) return SensorReading(null, "BTHome sensor", encrypted = true)
        var i = if (u8(d, 0) and 0x02 != 0) 7 else 1 // the MAC can come first
        val found = mutableListOf<SensorValue>()
        while (i < d.size) {
            val id = u8(d, i++)
            val number = BTHOME_NUMBERS[id]
            val state = BTHOME_STATES[id]
            val size = when {
                number != null -> number.size
                state != null -> 1
                id == 0x3A -> 1
                id == 0x3C -> 2
                id in BTHOME_SKIPPED -> BTHOME_SKIPPED.getValue(id)
                // These carry their own length.
                (id == 0x53 || id == 0x54) && i < d.size -> u8(d, i++)
                id == 0x3B && i < d.size -> 1 + (u8(d, i++) and 0x1F)
                // An object newer than this list: its length is unknown, so the rest can't be read.
                else -> break
            }
            if (i + size > d.size) break
            when {
                number != null -> found += SensorValue(
                    number.label, intLe(d, i, size, number.signed) * number.factor, number.unit, number.decimals
                )
                state != null -> found += SensorValue(state.first, text = if (u8(d, i) == 0) state.second else state.third)
                // A button that wasn't pressed is kept for now: the others are numbered by position.
                id == 0x3A -> found += SensorValue("Button", text = BUTTON_EVENTS[u8(d, i)], momentary = true)
                id == 0x3C -> found += SensorValue(
                    "Dial", momentary = true,
                    text = when (u8(d, i)) {
                        1 -> "Turned left"
                        2 -> "Turned right"
                        else -> null
                    }
                )
                id == 0x53 -> found += SensorValue(
                    "Text", text = String(d, i, size, Charsets.UTF_8).filterNot { it.isISOControl() }.trim().ifEmpty { null }
                )
            }
            i += size
        }
        // Two temperatures become "Temperature 1" and "Temperature 2".
        val counts = found.groupingBy { it.label }.eachCount()
        val seen = HashMap<String, Int>()
        val values = found.map { v ->
            if (counts.getValue(v.label) == 1) v
            else v.copy(label = "${v.label} ${seen.merge(v.label, 1, Int::plus)}")
        }.filter { (it.value != null || it.text != null) && plausible(it) }
        return SensorReading(null, "BTHome sensor", values).takeIf { found.isNotEmpty() }
    }

    // ---------------------------------------------------------------- Ruuvi, https://docs.ruuvi.com

    private fun ruuvi(d: ByteArray): SensorReading? = when {
        d.isEmpty() -> null
        u8(d, 0) == 5 && d.size >= 24 -> reading(
            "Ruuvi", "RuuviTag",
            temperature(s16be(d, 1).takeIf { it != -32768 }?.let { it / 200.0 }),
            humidity(u16be(d, 3).takeIf { it != 0xFFFF }?.let { it / 400.0 }),
            pressure(u16be(d, 5).takeIf { it != 0xFFFF }),
            voltage((u16be(d, 13) shr 5).takeIf { it != 0x7FF }?.let { it + 1600 }),
            acceleration(d, 7),
            u8(d, 15).takeIf { it != 0xFF }?.let { SensorValue("Movements counted", it.toDouble(), decimals = 0) }
        )
        u8(d, 0) == 3 && d.size >= 14 -> reading(
            "Ruuvi", "RuuviTag",
            temperature(u8(d, 3).takeIf { it < 100 }?.let { ((u8(d, 2) and 0x7F) + it / 100.0) * if (u8(d, 2) and 0x80 != 0) -1 else 1 }),
            humidity(u8(d, 1) / 2.0),
            pressure(u16be(d, 4)),
            voltage(u16be(d, 12).takeIf { it != 0 }),
            acceleration(d, 6)
        )
        u8(d, 0) == 6 && d.size >= 20 -> {
            val flags = u8(d, 16)
            fun index(at: Int, bit: Int) = ((u8(d, at) shl 1) or ((flags shr bit) and 1)).takeIf { it != 0x1FF }?.toDouble()
            reading(
                "Ruuvi", "Ruuvi Air",
                temperature(s16be(d, 1).takeIf { it != -32768 }?.let { it / 200.0 }),
                humidity(u16be(d, 3).takeIf { it != 0xFFFF }?.let { it / 400.0 }),
                u16be(d, 9).takeIf { it != 0xFFFF }?.let { SensorValue("CO₂", it.toDouble(), "ppm", 0) },
                u16be(d, 7).takeIf { it != 0xFFFF }?.let { SensorValue("PM2.5", it / 10.0, "µg/m³", 1) },
                index(11, 6)?.let { SensorValue("VOC index", it, decimals = 0) },
                index(12, 7)?.let { SensorValue("NOx index", it, decimals = 0) },
                pressure(u16be(d, 5).takeIf { it != 0xFFFF }),
                u8(d, 13).takeIf { it != 0xFF }?.let { SensorValue("Light", exp(it * ln(65536.0) / 254) - 1, "lx", 0) }
            )
        }
        else -> null
    }

    private fun acceleration(d: ByteArray, at: Int): SensorValue? {
        val axes = List(3) { s16be(d, at + it * 2) }
        if (axes.any { it == -32768 }) return null
        return SensorValue("Acceleration", sqrt(axes.sumOf { it.toDouble() * it }) / 1000, "g", 2)
    }

    // ---------------------------------------------------------------- Govee

    private val GOVEE_NAME = Regex("""^(?:Govee_|GV|B|H)H?(5\d{3})""")
    private val GOVEE_THREE_BYTE = setOf("5100", "5101", "5102", "5103", "5104", "5105", "5108", "5110", "5174", "5177", "5179")

    private fun govee(company: Int, raw: ByteArray, name: String?): SensorReading? {
        // Some models run an iBeacon's text straight on after their own data.
        val d = if (raw.size > 25 && String(raw, Charsets.ISO_8859_1).contains("INTELLI_ROCKS")) raw.copyOf(raw.size - 25) else raw
        val model = name?.let { GOVEE_NAME.find(it)?.groupValues?.get(1) }
        fun of(modelName: String?, vararg values: SensorValue?) =
            reading("Govee", if (modelName != null) "Govee H$modelName" else "Govee thermometer", *values)

        return when (company) {
            0xEC88 -> when (d.size) {
                6 -> of(model, *packed(d, 1, 4))
                7 -> of(model ?: "5074", *littleEndian(d, 1))
                9 -> of(model, *littleEndian(d, 1))
                else -> null
            }
            0x8801 -> if (d.size == 9 && u8(d, 0) == 0xEC) of(model ?: "5179", *littleEndian(d, 4)) else null
            // 0x0001 is Nokia's number, which Govee borrows, so the name has to say Govee too.
            else -> when {
                d.size == 6 && model == "5106" -> {
                    val v = intLe(d.reversedArray(), 0, 4, signed = false)
                    val magnitude = v and 0x7FFFFFFF
                    val t = (magnitude / 1_000_000) / 10.0
                    of(
                        model, temperature(if (v != magnitude) -t else t, GOVEE_RANGE),
                        humidity((magnitude % 1_000_000 / 1000) / 10.0),
                        SensorValue("PM2.5", (magnitude % 1000).toDouble(), "µg/m³", 0)
                    )
                }
                d.size == 8 && model == "5140" ->
                    if (d[7].toInt() != 0) null
                    else of(model, *packed(d, 2, null), SensorValue("CO₂", u16be(d, 5).toDouble(), "ppm", 0))
                (d.size == 6 || d.size == 8) && model in GOVEE_THREE_BYTE -> of(model, *packed(d, 2, 5))
                d.size == 9 && (model == "5178" || model == null && name?.startsWith("Govee_") == true) -> when (u8(d, 2)) {
                    0 -> of("5178", *packed(d, 3, 6))
                    // The second thermometer that comes with it, relayed by the first.
                    1 -> of("5178", *packed(d, 3, 6).map { it?.copy(label = "${it.label} (remote)") }.toTypedArray())
                    else -> null
                }
                else -> null
            }
        }
    }

    /** Temperature and humidity in three bytes, as one decimal number: 213442 is 21.3 °C and 44.2%. */
    private fun packed(d: ByteArray, at: Int, batteryAt: Int?): Array<SensorValue?> {
        val v = (u8(d, at) shl 16) or (u8(d, at + 1) shl 8) or u8(d, at + 2)
        val magnitude = v and 0x7FFFFF
        val t = (magnitude / 1000) / 10.0
        val status = batteryAt?.let { u8(d, it) } ?: 0
        val failed = status and 0x80 != 0
        val temperature = temperature(if (v and 0x800000 != 0) -t else t, GOVEE_RANGE).takeUnless { failed }
        return arrayOf(
            temperature,
            humidity((magnitude % 1000) / 10.0).takeIf { temperature != null },
            batteryAt?.let { battery(status and 0x7F) }
        )
    }

    private fun littleEndian(d: ByteArray, at: Int): Array<SensorValue?> = arrayOf(
        temperature(intLe(d, at, 2, signed = true) / 100.0, GOVEE_RANGE),
        humidity(intLe(d, at + 2, 2, signed = false) / 100.0),
        battery(u8(d, at + 4))
    )

    // ---------------------------------------------------------------- Xiaomi

    private val XIAOMI_MODELS = mapOf(
        0x01AA to "LYWSDCGQ", 0x045B to "LYWSD02", 0x16E4 to "LYWSD02MMC", 0x2542 to "LYWSD02MMC", 0x055B to "LYWSD03MMC",
        0x2832 to "MJWSD05MMC", 0x4C47 to "MJWSD05MMC", 0x55B5 to "MJWSD06MMC", 0x5BEA to "MJWSD06MMC",
        0x0347 to "CGG1", 0x0B48 to "CGG1", 0x066F to "CGDK2", 0x0576 to "CGD1", 0x0C3C to "CGC1",
        0x06D3 to "MHO-C303", 0x0387 to "MHO-C401", 0x0098 to "HHCCJCY01", 0x015D to "HHCCPOT002", 0x02DF to "JQJCY01YM"
    )

    /** Xiaomi's own "MiBeacon" packets. Newer models encrypt them. */
    private fun xiaomi(d: ByteArray, address: String): SensorReading? {
        if (d.size < 5) return null
        val control = intLe(d, 0, 2, signed = false).toInt()
        val hasObjects = control and 0x40 != 0
        if (!hasObjects || control and 0x80 != 0 || control shr 12 < 2) return null
        val product = intLe(d, 2, 2, signed = false).toInt()
        val model = XIAOMI_MODELS[product]
        val title = if (model != null) "Xiaomi $model" else "Xiaomi sensor"
        var i = 5
        if (control and 0x10 != 0) {
            if (d.size < 11 || !d.copyOfRange(5, 11).reversedArray().isAddress(address)) return null
            i = 11
        }
        // Locks, scales and lamps use these packets too, so an unknown model has to show it's a sensor.
        if (control and 0x08 != 0) return if (model != null) SensorReading("Xiaomi", title, encrypted = true) else null
        if (control and 0x20 != 0) {
            if (i >= d.size) return null
            if (u8(d, i++) and 0x20 != 0) i++
        }
        val values = mutableListOf<SensorValue?>()
        while (i + 3 <= d.size) {
            val type = intLe(d, i, 2, signed = false).toInt()
            val size = u8(d, i + 2)
            i += 3
            if (i + size > d.size) break
            when {
                type == 0x1004 && size == 2 -> values += temperature(intLe(d, i, 2, signed = true) / 10.0)
                type == 0x1006 && size == 2 -> values += humidity(intLe(d, i, 2, signed = false) / 10.0)
                type == 0x100D && size == 4 -> {
                    values += temperature(intLe(d, i, 2, signed = true) / 10.0)
                    values += humidity(intLe(d, i + 2, 2, signed = false) / 10.0)
                }
                type == 0x100A && size >= 1 -> values += battery(u8(d, i))
                // Lamps' light sensors send 0x1007 too, but as a yes or no.
                type == 0x1007 && size == 3 && model == "HHCCJCY01" ->
                    values += SensorValue("Light", intLe(d, i, 3, signed = false).toDouble(), "lx", 0)
                type == 0x1008 && size == 1 && u8(d, i) <= 100 -> values += SensorValue("Soil moisture", u8(d, i).toDouble(), "%", 0)
                type == 0x1009 && size == 2 -> values += SensorValue("Soil conductivity", intLe(d, i, 2, signed = false).toDouble(), "µS/cm", 0)
                type == 0x1010 && size == 2 -> values += SensorValue("Formaldehyde", intLe(d, i, 2, signed = false) / 100.0, "mg/m³", 2)
            }
            i += size
        }
        return reading("Xiaomi", title, *values.toTypedArray())
    }

    /**
     * The ATC and pvvx firmware people put on Xiaomi thermometers. The service data ID is a general one, so
     * the packet has to hold the device's own address, as both formats do.
     */
    private fun customFirmware(d: ByteArray, address: String): SensorReading? {
        val title = "Xiaomi (custom firmware)"
        return when {
            d.size == 13 && d.copyOf(6).isAddress(address) -> reading(
                "Xiaomi", title,
                temperature(s16be(d, 6) / 10.0), humidity(u8(d, 8).toDouble()), battery(u8(d, 9)), voltage(u16be(d, 10))
            )
            d.size == 15 && d.copyOf(6).reversedArray().isAddress(address) -> reading(
                "Xiaomi", title,
                temperature(intLe(d, 6, 2, signed = true) / 100.0), humidity(intLe(d, 8, 2, signed = false) / 100.0),
                battery(u8(d, 12)), voltage(intLe(d, 10, 2, signed = false).toInt())
            )
            else -> null
        }
    }

    // ---------------------------------------------------------------- shared

    private val GOVEE_RANGE = -40.0..100.0
    private val TEMPERATURE_RANGE = -100.0..200.0

    private fun reading(brand: String, title: String, vararg values: SensorValue?): SensorReading? =
        values.filterNotNull().takeIf { it.isNotEmpty() }?.let { SensorReading(brand, title, it) }

    private fun temperature(c: Double?, range: ClosedFloatingPointRange<Double> = TEMPERATURE_RANGE) =
        c?.takeIf { it in range }?.let { SensorValue("Temperature", it, CELSIUS, 1) }

    private fun humidity(percent: Double?) = percent?.takeIf { it in 0.0..100.0 }?.let { SensorValue("Humidity", it, "%", 1) }

    private fun pressure(pascalsOver50k: Int?) = pascalsOver50k?.let { SensorValue("Pressure", (it + 50_000) / 100.0, "hPa", 1) }

    private fun battery(percent: Int) = percent.takeIf { it <= 100 }?.let { SensorValue("Battery", it.toDouble(), "%", 0) }

    private fun voltage(millivolts: Int?) = millivolts?.let { SensorValue("Battery voltage", it / 1000.0, "V", 2) }

    private fun plausible(v: SensorValue) = v.unit != "%" || v.value == null || v.value <= 100.0

    private fun ByteArray.isAddress(address: String) = toHex().equals(address.replace(":", ""), ignoreCase = true)

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun u16be(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
    private fun s16be(b: ByteArray, i: Int) = u16be(b, i).toShort().toInt()

    private fun intLe(b: ByteArray, at: Int, size: Int, signed: Boolean): Long {
        var v = 0L
        for (k in size - 1 downTo 0) v = (v shl 8) or u8(b, at + k).toLong()
        return if (signed && u8(b, at + size - 1) and 0x80 != 0) v - (1L shl (8 * size)) else v
    }
}
