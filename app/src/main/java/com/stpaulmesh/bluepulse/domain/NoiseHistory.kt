/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.domain

import java.time.DayOfWeek
import java.time.LocalDate

/** What was heard during one clock hour of one day, on the phone's own clock. */
data class NoiseHour(
    val epochDay: Long,
    val hour: Int,
    /** Seconds of reliable listening. */
    val seconds: Int,
    /** Devices in earshot, added up over those seconds. */
    val deviceSeconds: Long,
    /** Times reception suddenly dropped and came back, as when a microwave oven runs. */
    val drops: Int = 0
) {
    val devices: Double get() = if (seconds == 0) 0.0 else deviceSeconds.toDouble() / seconds
    val weekday: DayOfWeek get() = LocalDate.ofEpochDay(epochDay).dayOfWeek
}

/** An hour of the day, averaged over the [days] it was measured on. */
data class HourOfDay(val hour: Int, val devices: Double, val days: Int)

/** A weekday, and how many [extra] devices it has compared with what's usual at the same hours. */
data class BusyDay(val day: DayOfWeek, val extra: Double)

data class NoiseSummary(
    /** One entry per hour of the day; null where nothing was measured. */
    val hours: List<HourOfDay?>,
    val week: Map<DayOfWeek, List<Double?>>,
    val listenedSeconds: Long,
    val days: Int,
    val drops: Int,
    /** Set once enough hours have been measured to compare. */
    val busiest: HourOfDay?,
    val quietest: HourOfDay?,
    /** False when the busiest and quietest hours are too alike to call. */
    val hoursDiffer: Boolean,
    val busiestDay: BusyDay?,
    /** The hour drops are most frequent, when there are enough of them to say. */
    val dropHour: Int?
) {
    val isEmpty: Boolean get() = listenedSeconds == 0L
}

object NoiseStats {
    /** Less listening than this within an hour says little about it. */
    const val MIN_SECONDS = 60
    /** An hour counts toward the ranking once it's been measured on this many days... */
    const val MIN_DAYS = 2
    /** ...and there's a ranking once this many hours have. */
    const val MIN_HOURS = 3
    private const val MIN_DIFFERENCE = 2.0
    private const val MIN_RATIO = 1.25
    private const val MIN_DAYS_FOR_WEEK = 7
    private const val MIN_WEEKDAYS = 3
    private const val MIN_DROPS = 3

    fun summarize(all: List<NoiseHour>): NoiseSummary {
        val measured = all.filter { it.seconds >= MIN_SECONDS }
        val hours = List(24) { h ->
            measured.filter { it.hour == h }.takeIf { it.isNotEmpty() }?.let { slot ->
                // Each day counts the same, however long the app was open that day.
                HourOfDay(h, slot.map { it.devices }.average(), slot.size)
            }
        }
        val ranked = hours.filterNotNull().filter { it.days >= MIN_DAYS }.takeIf { it.size >= MIN_HOURS }
        val busiest = ranked?.maxByOrNull { it.devices }
        val quietest = ranked?.minByOrNull { it.devices }
        return NoiseSummary(
            hours = hours,
            week = DayOfWeek.entries.associateWith { day ->
                List(24) { h -> measured.filter { it.hour == h && it.weekday == day }.map { it.devices }.takeIf { it.isNotEmpty() }?.average() }
            },
            listenedSeconds = all.sumOf { it.seconds.toLong() },
            days = all.filter { it.seconds > 0 }.distinctBy { it.epochDay }.size,
            drops = all.sumOf { it.drops },
            busiest = busiest,
            quietest = quietest,
            hoursDiffer = busiest != null && quietest != null &&
                busiest.devices - quietest.devices >= MIN_DIFFERENCE && busiest.devices >= quietest.devices * MIN_RATIO,
            busiestDay = busiestDay(measured, hours),
            dropHour = dropHour(all)
        )
    }

    /**
     * Days are compared hour by hour: if Mondays were only measured at rush hour and Sundays only at night,
     * plain averages would call Monday busy when it's the hour that was.
     */
    private fun busiestDay(measured: List<NoiseHour>, hours: List<HourOfDay?>): BusyDay? {
        if (measured.distinctBy { it.epochDay }.size < MIN_DAYS_FOR_WEEK) return null
        // An hour heard on a single weekday can't tell weekdays apart.
        val comparable = measured.groupBy { it.hour }.values.filter { slot -> slot.distinctBy { it.weekday }.size >= 2 }.flatten()
        val days = comparable.groupBy { it.weekday }.filterValues { it.size >= MIN_HOURS }
        if (days.size < MIN_WEEKDAYS) return null
        val (day, extra) = days.mapValues { (_, slots) -> slots.map { it.devices - hours[it.hour]!!.devices }.average() }.maxBy { it.value }
        return BusyDay(day, extra).takeIf { extra >= MIN_DIFFERENCE }
    }

    private fun dropHour(all: List<NoiseHour>): Int? = all.groupBy { it.hour }
        .filterValues { slots -> slots.sumOf { it.drops } >= MIN_DROPS }
        .maxByOrNull { (_, slots) -> slots.sumOf { it.drops }.toDouble() / slots.sumOf { it.seconds }.coerceAtLeast(MIN_SECONDS) }?.key
}

/**
 * Picks out drops that haven't been counted yet. The detector looks at the last ten minutes each time, so it
 * reports the same drop again and again, and a part of it once its start has scrolled away.
 */
class DropCounter {
    private var countedUntilMs = 0L

    /** When each new drop started. */
    @Synchronized
    fun newDrops(bursts: List<ReceptionBurst>): List<Long> = bursts
        .filter { !it.ongoing && it.startMs >= countedUntilMs }
        .map { countedUntilMs = maxOf(countedUntilMs, it.endMs); it.startMs }
}
