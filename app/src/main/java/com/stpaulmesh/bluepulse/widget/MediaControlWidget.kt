/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.widget

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.stpaulmesh.bluepulse.hid.HidDeviceController
import com.stpaulmesh.bluepulse.hid.HidReports

/**
 * Home-screen media buttons. While the Bluetooth remote is connected to a computer or TV they
 * control that; otherwise they control what's playing on the phone (or its headphones).
 */
class MediaControlWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Content() }
    }

    @Composable
    private fun Content() {
        Row(
            GlanceModifier.fillMaxSize().cornerRadius(16.dp).background(Color(0xFF0B1A2E)).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MediaKey.entries.forEach { key ->
                Box(
                    GlanceModifier.defaultWeight().fillMaxHeight()
                        .clickable(actionRunCallback<MediaKeyAction>(actionParametersOf(KEY to key.name))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        key.symbol,
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 22.sp, textAlign = TextAlign.Center)
                    )
                }
            }
        }
    }

    companion object {
        val KEY = ActionParameters.Key<String>("key")
    }
}

enum class MediaKey(val symbol: String, val hidUsage: Int, val keyCode: Int) {
    PREVIOUS("⏮", HidReports.PREV_TRACK, KeyEvent.KEYCODE_MEDIA_PREVIOUS),
    VOLUME_DOWN("−", HidReports.VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN),
    PLAY_PAUSE("⏯", HidReports.PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
    VOLUME_UP("+", HidReports.VOLUME_UP, KeyEvent.KEYCODE_VOLUME_UP),
    NEXT("⏭", HidReports.NEXT_TRACK, KeyEvent.KEYCODE_MEDIA_NEXT)
}

class MediaKeyAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val key = runCatching { MediaKey.valueOf(parameters[MediaControlWidget.KEY].orEmpty()) }.getOrNull() ?: return
        val remote = HidDeviceController.active
        if (remote != null && remote.status.value.connected) {
            remote.mediaKey(key.hidUsage)
            return
        }
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        when (key) {
            MediaKey.VOLUME_UP -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            MediaKey.VOLUME_DOWN -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            else -> {
                val now = SystemClock.uptimeMillis()
                audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, key.keyCode, 0))
                audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, key.keyCode, 0))
            }
        }
    }
}

class MediaControlWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MediaControlWidget()
}
