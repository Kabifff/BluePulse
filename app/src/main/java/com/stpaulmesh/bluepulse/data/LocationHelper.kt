/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.stpaulmesh.bluepulse.domain.GeoPoint
import kotlin.math.roundToInt

/**
 * The phone's most recent known position, if Location permission was granted. Uses Android's
 * cached fix (no GPS is switched on by Blue Pulse), so it's approximate and costs no battery.
 */
object LocationHelper {
    /** A position, when Android worked it out, and how far off it may be. */
    data class Fix(val point: GeoPoint, val timeMs: Long, val accuracyM: Int?)

    private var cached: Fix? = null
    private var cachedAt = 0L

    fun lastKnown(context: Context): GeoPoint? = lastFix(context)?.point

    @Synchronized
    @SuppressLint("MissingPermission")
    fun lastFix(context: Context): Fix? {
        val now = System.currentTimeMillis()
        if (now - cachedAt < 30_000) return cached
        cachedAt = now
        val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (!granted) {
            cached = null
            cachedAt = 0L // look again as soon as it's granted
            return null
        }
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val best: Location? = runCatching {
            lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
        }.getOrNull()
        cached = best?.takeIf { now - it.time < 30 * 60_000 }?.let {
            Fix(GeoPoint(it.latitude, it.longitude), it.time, if (it.hasAccuracy()) it.accuracy.roundToInt() else null)
        }
        return cached
    }
}
