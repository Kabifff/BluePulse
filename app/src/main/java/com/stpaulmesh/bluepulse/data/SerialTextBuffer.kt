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

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The scroll-back of a serial terminal. Incoming bytes are shown as text (or as hex), optionally
 * with a timestamp at the start of each line, and complete lines are also published one by one
 * for the plotter.
 */
class SerialTextBuffer(
    private val maxChars: Int = 20_000,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text
    private val _lines = MutableSharedFlow<String>(extraBufferCapacity = 128)
    val lines: SharedFlow<String> = _lines

    @Volatile var timestamps: Boolean = false
    @Volatile var hexView: Boolean = false

    private val lineBuffer = StringBuilder()
    private var atLineStart = true
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun appendIncoming(bytes: ByteArray) {
        if (hexView) {
            append(prefix() + bytes.joinToString(" ") { "%02X".format(it) } + "\n")
            atLineStart = true
        } else {
            append(stamp(String(bytes, Charsets.UTF_8)))
        }
        val decoded = String(bytes, Charsets.UTF_8)
        lineBuffer.append(decoded)
        var nl = lineBuffer.indexOf("\n")
        while (nl >= 0) {
            _lines.tryEmit(lineBuffer.substring(0, nl).trimEnd('\r'))
            lineBuffer.delete(0, nl + 1)
            nl = lineBuffer.indexOf("\n")
        }
        if (lineBuffer.length > 4_096) lineBuffer.setLength(0)
    }

    /** Shows something the user sent (local echo) or a status line, on its own line. */
    @Synchronized
    fun appendLocal(text: String) {
        val start = if (atLineStart) "" else "\n"
        append(start + prefix() + text.trimEnd('\r', '\n') + "\n")
        atLineStart = true
    }

    @Synchronized
    fun clear() {
        _text.value = ""
        lineBuffer.setLength(0)
        atLineStart = true
    }

    private fun append(s: String) {
        val joined = _text.value + s
        _text.value = if (joined.length > maxChars) joined.takeLast(maxChars) else joined
    }

    private fun prefix(): String = if (timestamps) "[${timeFmt.format(Date(clock()))}] " else ""

    /** Inserts a timestamp at the start of every line in [s]. */
    private fun stamp(s: String): String {
        if (!timestamps) {
            if (s.isNotEmpty()) atLineStart = s.endsWith("\n")
            return s
        }
        val out = StringBuilder()
        for (ch in s) {
            if (atLineStart && ch != '\r') {
                out.append(prefix())
                atLineStart = false
            }
            out.append(ch)
            if (ch == '\n') atLineStart = true
        }
        return out.toString()
    }
}
