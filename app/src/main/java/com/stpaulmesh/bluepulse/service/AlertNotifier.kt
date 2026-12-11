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
import com.stpaulmesh.bluepulse.domain.TrackerAlert

/** Posts a high-priority notification when an item tracker seems to be traveling with you. */
object AlertNotifier {
    private const val CHANNEL_ID = "BluePulseTrackerAlerts"

    fun trackerFollowing(context: Context, alert: TrackerAlert, name: String?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Tracker alerts", NotificationManager.IMPORTANCE_HIGH)
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }

        val minutes = (alert.lastSeenMs - alert.firstSeenMs) / 60_000
        val open = PendingIntent.getActivity(
            context, 2, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle("Possible tracker nearby")
            .setContentText("${alert.type.label} ${name?.let { "($it) " } ?: ""}has been near you for $minutes min.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "${alert.type.label} ${alert.deviceAddress} has been seen ${alert.detectionCount} times over $minutes minutes. " +
                        "If you don't own it, open Blue Pulse and use the proximity radar to find it."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(alert.deviceAddress.hashCode(), notification)
        }
    }
}
