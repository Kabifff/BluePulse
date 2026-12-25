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
import com.stpaulmesh.bluepulse.domain.TrackerAlert

/** Tracker warnings, "your favorite is nearby", "left behind" and "new device detected" notifications. */
object AlertNotifier {
    private const val TRACKER_CHANNEL = "BluePulseTrackerAlerts"
    private const val DEVICE_CHANNEL = "BluePulseDeviceAlerts"
    private const val NEW_DEVICE_ID = 4242
    private const val PHONE_RINGING_ID = 4343
    private var lastNewDeviceAlert = 0L

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(TRACKER_CHANNEL, "Tracker alerts", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(DEVICE_CHANNEL, "Device alerts", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun openApp(context: Context, code: Int) = PendingIntent.getActivity(
        context, code, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    @SuppressLint("MissingPermission") // checked by canNotify()
    fun trackerFollowing(context: Context, alert: TrackerAlert, name: String?) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val minutes = (alert.lastSeenMs - alert.firstSeenMs) / 60_000
        val where = if (alert.distinctPlaces >= 2) " at ${alert.distinctPlaces} different places" else ""
        val notification = NotificationCompat.Builder(context, TRACKER_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle("Possible tracker nearby")
            .setContentText("${alert.type.label} ${name?.let { "($it) " } ?: ""}has been near you for $minutes min$where.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "${alert.type.label} ${alert.deviceAddress} has been seen ${alert.detectionCount} times over $minutes minutes$where. " +
                        "If you don't own it, open Blue Pulse and use the finder to locate it."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(context, 2))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(alert.deviceAddress.hashCode(), notification) }
    }

    @SuppressLint("MissingPermission") // checked by canNotify()
    fun lowBattery(context: Context, label: String, percent: Int) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, DEVICE_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle("$label: battery low")
            .setContentText("$percent% left. Time to charge it.")
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 46, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, "battery"),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("low:" + label).hashCode(), notification) }
    }

    @SuppressLint("MissingPermission") // checked by canNotify()
    fun favoriteNearby(context: Context, name: String, address: String) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, DEVICE_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle("$name is nearby")
            .setContentText("Your favorite device $address is in range again.")
            .setContentIntent(openApp(context, 3))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("fav$address").hashCode(), notification) }
    }

    @SuppressLint("MissingPermission") // checked by canNotify()
    fun leftBehind(context: Context, name: String, address: String, lat: Double?, lon: Double?) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val tap = if (lat != null && lon != null) {
            PendingIntent.getActivity(
                context, ("left$address").hashCode(),
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:$lat,$lon?q=$lat,$lon(${android.net.Uri.encode(name)})")),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        } else openApp(context, 5)
        val notification = NotificationCompat.Builder(context, TRACKER_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle("Did you leave $name behind?")
            .setContentText(
                if (lat != null) "Out of range for 2 minutes. Tap to see where it was last heard."
                else "$address has been out of range for 2 minutes."
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("left$address").hashCode(), notification) }
    }

    @SuppressLint("MissingPermission") // checked by canNotify()
    fun phoneRinging(context: Context, name: String) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val stop = PendingIntent.getBroadcast(
            context, PHONE_RINGING_ID, Intent(context, PhoneRingerStopReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, TRACKER_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle("Here's your phone")
            .setContentText("$name's button was pressed. Press it again, or tap Stop, to quiet the phone.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(context, 6))
            .addAction(0, "Stop", stop)
            .setDeleteIntent(stop)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(PHONE_RINGING_ID, notification) }
    }

    fun cancelPhoneRinging(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(PHONE_RINGING_ID) }
    }

    @SuppressLint("MissingPermission") // checked by canNotify()
    fun newDevice(context: Context, name: String, totalThisSession: Int) {
        if (!canNotify(context)) return
        val now = System.currentTimeMillis()
        if (now - lastNewDeviceAlert < 10_000) return // at most one sound every 10 s
        lastNewDeviceAlert = now
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, DEVICE_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle("New Bluetooth device: $name")
            .setContentText("$totalThisSession devices detected this session.")
            .setContentIntent(openApp(context, 4))
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NEW_DEVICE_ID, notification) }
    }
}
