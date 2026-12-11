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
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.stpaulmesh.bluepulse.MainActivity

class BluePulseStatusWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = context.getSharedPreferences(WidgetUpdater.PREFS, Context.MODE_PRIVATE)
        val level = prefs.getString(WidgetUpdater.KEY_LEVEL, "IDLE") ?: "IDLE"
        val count = prefs.getInt(WidgetUpdater.KEY_COUNT, 0)
        provideContent {
            GlanceContent(level, count)
        }
    }

    @Composable
    private fun GlanceContent(level: String, count: Int) {
        val (label, color) = when (level) {
            "LOW" -> "CLEAR" to Color(0xFF66BB6A)
            "MEDIUM" -> "MODERATE" to Color(0xFFFFCA28)
            "HIGH" -> "HIGH" to Color(0xFFFFA726)
            "SEVERE" -> "SEVERE" to Color(0xFFEF5350)
            else -> "NOT SCANNING" to Color(0xFF90A4AE)
        }
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(16.dp)
                .background(Color(0xFF0B1A2E))
                .padding(12.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Blue Pulse Monitor",
                style = TextStyle(color = ColorProvider(Color.White), fontSize = 13.sp)
            )
            Spacer(modifier = GlanceModifier.height(6.dp))
            Text(
                text = "Spectrum Health: $label",
                style = TextStyle(color = ColorProvider(color), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            )
            if (level != "IDLE") {
                Text(
                    text = "$count active device${if (count == 1) "" else "s"}",
                    style = TextStyle(color = ColorProvider(Color(0xFFB0BEC5)), fontSize = 12.sp)
                )
            }
        }
    }
}

class BluePulseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BluePulseStatusWidget()
}

object WidgetUpdater {
    const val PREFS = "bluepulse_widget"
    const val KEY_LEVEL = "level"
    const val KEY_COUNT = "count"

    suspend fun push(context: Context, level: String, count: Int, force: Boolean = false) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!force && prefs.getString(KEY_LEVEL, null) == level && prefs.getInt(KEY_COUNT, -1) == count) return
        prefs.edit().putString(KEY_LEVEL, level).putInt(KEY_COUNT, count).apply()
        runCatching { BluePulseStatusWidget().updateAll(context) }
    }
}
