/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.stpaulmesh.bluepulse.MainActivity
import com.stpaulmesh.bluepulse.R
import com.stpaulmesh.bluepulse.domain.EarbudsReading

/** The earbuds "popup": a quiet notification with each earbud's and the case's battery. */
object EarbudsNotifier {
    private const val CHANNEL = "BluePulseEarbuds"
    private const val ID = 4545
    /** The popup clears itself after a while; it comes back when something changes. */
    private const val TIMEOUT_MS = 60_000L

    @SuppressLint("MissingPermission") // checked below
    fun show(context: Context, r: EarbudsReading, connectedName: String?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Earbuds battery", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
        val open = PendingIntent.getActivity(
            context, 45, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, "earbuds"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle(connectedName ?: r.model)
            .setContentText(summary(r))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setTimeoutAfter(TIMEOUT_MS)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(ID, n) }
    }

    fun cancel(context: Context) = runCatching { NotificationManagerCompat.from(context).cancel(ID) }

    /** "L 80% · R 70% ⚡ · Case 40%" */
    fun summary(r: EarbudsReading): String {
        fun part(label: String, level: Int?, charging: Boolean) =
            level?.let { "$label $it%" + if (charging) " ⚡" else "" }
        val parts = if (r.isHeadphones) {
            listOfNotNull(part("Battery", r.left ?: r.right, r.leftCharging || r.rightCharging))
        } else {
            listOfNotNull(part("L", r.left, r.leftCharging), part("R", r.right, r.rightCharging), part("Case", r.case, r.caseCharging))
        }
        return parts.joinToString(" · ").ifEmpty { "Battery not reported yet" }
    }
}
