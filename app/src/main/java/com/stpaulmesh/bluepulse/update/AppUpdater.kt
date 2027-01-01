/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.update

import kotlinx.coroutines.flow.StateFlow

/** A newer release found on the update server. */
data class ReleaseInfo(
    val version: String,
    val title: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String,
    val apkName: String,
    val apkSizeBytes: Long,
    /** SHA-256 of the APK, when the release publishes one. */
    val sha256: String?
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progress: Float?) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo) : UpdateState
    /** Android needs "Install unknown apps" allowed for Blue Pulse first (one time). */
    data class NeedsPermission(val release: ReleaseInfo) : UpdateState
    /** The system install screen is showing; Android takes it from here. */
    data class Installing(val release: ReleaseInfo) : UpdateState
    data class Failed(val message: String, val release: ReleaseInfo? = null) : UpdateState
}

/**
 * Checks for, downloads and installs new versions. Only the GitHub build has one; the
 * store build (F-Droid / Google Play) gets updates from the store. Nothing here runs unless the user turns updates on.
 */
interface AppUpdater {
    val state: StateFlow<UpdateState>
    suspend fun check()
    suspend fun download()
    /** Hands the verified APK to Android's installer; the user confirms the install there. */
    suspend fun install()
    /** Deletes a downloaded APK and goes back to idle. */
    fun reset()
}

/** Compares dotted version names such as "1.2.0", "v1.10", "1.3.0-beta2". */
object VersionCompare {
    private fun parts(v: String): Pair<List<Int>, String?> {
        val clean = v.trim().removePrefix("v").removePrefix("V")
        val main = clean.substringBefore('-').substringBefore('+')
        val pre = clean.substringAfter('-', "").substringBefore('+').ifEmpty { null }
        return main.split('.').map { it.toIntOrNull() ?: 0 } to pre
    }

    /** Negative if [a] is older than [b], zero if the same, positive if newer. */
    fun compare(a: String, b: String): Int {
        val (na, pa) = parts(a)
        val (nb, pb) = parts(b)
        for (i in 0 until maxOf(na.size, nb.size)) {
            val d = na.getOrElse(i) { 0 } - nb.getOrElse(i) { 0 }
            if (d != 0) return d
        }
        return when {
            pa == null && pb == null -> 0
            pa == null -> 1 // a release beats a pre-release of the same number
            pb == null -> -1
            else -> pa.compareTo(pb)
        }
    }

    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0
}

/** Update policy for the GitHub build. Automatic checking and installing are strictly opt-in. */
enum class UpdateMode(
    val prefValue: String,
    val label: String,
    val shortLabel: String
) {
    MANUAL("manual", "Manual only (check on demand)", "Manual"),
    AUTO_CHECK("auto_check", "Opt-in: Check automatically (notify me)", "Auto check"),
    AUTO_INSTALL("auto_install", "Opt-in: Check, download & install automatically", "Auto install");

    companion object {
        fun fromPref(raw: String?): UpdateMode =
            entries.firstOrNull { it.prefValue.equals(raw?.trim(), ignoreCase = true) } ?: MANUAL
    }
}

/** Periodic background check frequency when automatic checking is opted in. */
enum class UpdateInterval(
    val prefValue: String,
    val label: String,
    val shortLabel: String,
    val intervalMs: Long
) {
    STARTUP_ONLY("startup_only", "Startup only (no periodic check)", "Startup", 0L),
    EVERY_6_HOURS("6h", "Every 6 hours", "6h", 6L * 3_600_000L),
    EVERY_12_HOURS("12h", "Every 12 hours", "12h", 12L * 3_600_000L),
    EVERY_24_HOURS("24h", "Every 24 hours", "24h", 24L * 3_600_000L),
    WEEKLY("weekly", "Once a week", "Weekly", 7L * 24L * 3_600_000L);

    companion object {
        fun fromPref(raw: String?): UpdateInterval =
            entries.firstOrNull { it.prefValue.equals(raw?.trim(), ignoreCase = true) } ?: EVERY_24_HOURS
    }
}

object UpdateSchedule {
    fun shouldRunScheduledCheck(
        mode: UpdateMode,
        checkOnStartup: Boolean,
        interval: UpdateInterval,
        lastCheckMs: Long,
        nowMs: Long,
        isStartup: Boolean
    ): Boolean {
        if (mode == UpdateMode.MANUAL) return false
        val period = interval.intervalMs
        if (isStartup) {
            if (checkOnStartup) return true
            return period > 0L && (lastCheckMs <= 0L || (nowMs - lastCheckMs) >= period)
        }
        if (period <= 0L) return false
        return lastCheckMs <= 0L || (nowMs - lastCheckMs) >= period
    }
}
