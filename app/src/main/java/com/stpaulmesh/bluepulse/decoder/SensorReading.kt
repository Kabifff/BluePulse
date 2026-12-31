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

import java.util.Locale
import kotlin.math.pow
import kotlin.math.round

/** One thing a sensor measured. Either a number with a [unit], or a [text] such as "Open". */
data class SensorValue(
    val label: String,
    val value: Double? = null,
    val unit: String = "",
    /** The most decimals worth showing. */
    val decimals: Int = 1,
    val text: String? = null,
    /** A button press rather than a state, so it goes out of date in seconds. */
    val momentary: Boolean = false,
    val timeMs: Long = 0
) {
    fun format(fahrenheit: Boolean, maxDecimals: Int = decimals, locale: Locale = Locale.getDefault()): String {
        val number = value ?: return text.orEmpty()
        val isTemperature = unit == CELSIUS
        val shown = if (isTemperature && fahrenheit) number * 9 / 5 + 32 else number
        val scale = 10.0.pow(maxDecimals)
        val rounded = round(shown * scale) / scale + 0.0 // + 0.0 turns -0.0 into 0.0
        // 21.0 °C keeps its decimal so a list doesn't jump about; "45.0%" and "1013.0 hPa" don't need one.
        val places = if (isTemperature) maxDecimals else (0..maxDecimals).first { p ->
            p == maxDecimals || round(rounded * 10.0.pow(p)) / 10.0.pow(p) == rounded
        }
        val digits = String.format(locale, "%.${places}f", rounded)
        return when {
            isTemperature -> digits + "\u00A0" + if (fahrenheit) "°F" else "°C"
            unit.isEmpty() || unit == "%" || unit == "°" -> digits + unit
            else -> "$digits\u00A0$unit"
        }
    }

    companion object {
        const val CELSIUS = "°C"
    }
}

/** What a Bluetooth sensor broadcasts about its surroundings. Nothing here needs a connection. */
data class SensorReading(
    /** The maker, or null for an open format any maker can use. */
    val brand: String?,
    /** "Govee H5075", "RuuviTag", "BTHome sensor". */
    val title: String,
    val values: List<SensorValue> = emptyList(),
    /** The sensor scrambles its values, so only its owner's app can read them. */
    val encrypted: Boolean = false
) {
    /**
     * This packet's values on top of [previous]'s. Many sensors send the temperature in one packet and the
     * humidity in the next, so a packet alone is often half a reading.
     */
    fun mergedWith(previous: SensorReading?, now: Long): SensorReading {
        val stamped = values.map { it.copy(timeMs = now) }
        if (previous == null) return copy(values = stamped)
        if (previous.title != title) return if (values.isEmpty() && previous.values.isNotEmpty()) previous else copy(values = stamped)
        val fresh = stamped.associateBy { it.label }
        val kept = previous.values.mapNotNull { old ->
            fresh[old.label] ?: old.takeIf { now - it.timeMs <= if (it.momentary) MOMENTARY_MS else KEEP_MS }
        }
        val known = kept.mapTo(HashSet()) { it.label }
        return copy(values = kept + stamped.filter { it.label !in known })
    }

    /** The reading in a few words for a list: "21.4 °C · 45%". Null when there's nothing to show. */
    fun headline(fahrenheit: Boolean, locale: Locale = Locale.getDefault()): String? {
        val climate = listOfNotNull(
            values.firstOrNull { it.unit == SensorValue.CELSIUS },
            values.firstOrNull { it.label.startsWith("Humidity") }
        )
        // Percentages and air values are clear enough without a label only next to a temperature.
        if (climate.any { it.unit == SensorValue.CELSIUS }) {
            return climate.joinToString(" · ") { it.format(fahrenheit, if (it.unit == "%") 0 else 1, locale) }
        }
        return values.sortedBy { it.label.startsWith("Battery") }.take(2)
            .joinToString(" · ") { "${it.label}: ${it.format(fahrenheit, locale = locale)}" }
            .ifEmpty { null }
    }

    companion object {
        /** How long a value stands when newer packets don't repeat it. */
        const val KEEP_MS = 10 * 60_000L
        const val MOMENTARY_MS = 10_000L
    }
}
