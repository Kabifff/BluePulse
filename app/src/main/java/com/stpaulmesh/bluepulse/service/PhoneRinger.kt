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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Where's my phone?": pressing a key finder's button plays the alarm sound on this phone, even
 * on silent, for up to [MAX_SECONDS] seconds. Pressing it again (or Stop on the notification) ends it.
 */
object PhoneRinger {
    const val MAX_SECONDS = 30
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ringtone: Ringtone? = null
    private var stopJob: Job? = null

    @Synchronized
    fun toggle(context: Context, name: String) {
        if (ringtone?.isPlaying == true) stop(context) else start(context, name)
    }

    @Synchronized
    fun start(context: Context, name: String) {
        val app = context.applicationContext
        val uri = RingtoneManager.getActualDefaultRingtoneUri(app, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        ringtone?.stop()
        ringtone = uri?.let { runCatching { RingtoneManager.getRingtone(app, it) }.getOrNull() }?.apply {
            audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= 28) isLooping = true
            runCatching { play() }
        }
        AlertNotifier.phoneRinging(app, name)
        stopJob?.cancel()
        stopJob = scope.launch {
            delay(MAX_SECONDS * 1_000L)
            stop(app)
        }
    }

    @Synchronized
    fun stop(context: Context) {
        runCatching { ringtone?.stop() }
        ringtone = null
        stopJob?.cancel()
        stopJob = null
        AlertNotifier.cancelPhoneRinging(context.applicationContext)
    }
}

/** The Stop button on the "ringing" notification. Not exported: only Blue Pulse's own notification can send it. */
class PhoneRingerStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = PhoneRinger.stop(context)
}
