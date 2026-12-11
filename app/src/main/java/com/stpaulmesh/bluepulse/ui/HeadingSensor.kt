/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.stpaulmesh.bluepulse.domain.DirectionEstimator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Which way the user is facing. Works whether the phone is held flat (top edge points ahead)
 * or upright against the chest (the back of the phone points ahead), and blends smoothly between.
 */
class HeadingSensor(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val sensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val matrix = FloatArray(9)
    private var smoothed: Float? = null

    val available: Boolean get() = sensor != null

    private val _heading = MutableStateFlow<Float?>(null)
    val heading: StateFlow<Float?> = _heading

    fun start() {
        sensor?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        // World frame: x = east, y = north. Device Y axis = top edge; device -Z = out of the back.
        val yEast = matrix[1]
        val yNorth = matrix[4]
        val backEast = -matrix[2]
        val backNorth = -matrix[5]
        val (east, north) = if (hypot(backEast, backNorth) > hypot(yEast, yNorth)) backEast to backNorth else yEast to yNorth
        val raw = DirectionEstimator.normalize(Math.toDegrees(atan2(east.toDouble(), north.toDouble())).toFloat())
        val prev = smoothed
        val next = if (prev == null) raw else DirectionEstimator.normalize(prev + 0.3f * DirectionEstimator.delta(prev, raw))
        smoothed = next
        _heading.value = next
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
