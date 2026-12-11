/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.min
import kotlin.math.sin

/** "Geiger counter" style tone: stronger signal = higher pitch. */
class SignalAudioRadarGenerator {

    private var audioTrack: AudioTrack? = null

    fun startPitchToneForRssi(rssi: Int) {
        stopTone()

        val normalized = ((rssi + 100).coerceIn(0, 70)) / 70.0
        val frequencyHz = 300.0 + (normalized * 1500.0)
        val sampleRate = 44100
        val durationMs = 150
        val numSamples = (durationMs * sampleRate) / 1000
        val fadeSamples = sampleRate / 200 // 5 ms fade in/out to avoid clicks
        val generatedSnd = ByteArray(2 * numSamples)

        var idx = 0
        for (i in 0 until numSamples) {
            val envelope = min(1.0, min(i, numSamples - 1 - i) / fadeSamples.toDouble())
            val dVal = sin(2.0 * Math.PI * i.toDouble() / (sampleRate / frequencyHz)) * envelope * 0.8
            val valShort = (dVal * 32767).toInt().toShort()
            generatedSnd[idx++] = (valShort.toInt() and 0x00ff).toByte()
            generatedSnd[idx++] = ((valShort.toInt() and 0xff00) ushr 8).toByte()
        }

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(generatedSnd.size)
                .build()
        }.getOrNull() ?: return

        audioTrack = track
        track.write(generatedSnd, 0, generatedSnd.size)
        runCatching { track.play() }
    }

    fun stopTone() {
        audioTrack?.let {
            runCatching { it.stop() }
            it.release()
        }
        audioTrack = null
    }
}
