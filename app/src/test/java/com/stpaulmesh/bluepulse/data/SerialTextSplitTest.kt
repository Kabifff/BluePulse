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

import org.junit.Assert.assertEquals
import org.junit.Test

class SerialTextSplitTest {
    private fun feed(text: String, size: Int): String {
        val buf = SerialTextBuffer()
        text.toByteArray(Charsets.UTF_8).toList().chunked(size).forEach { buf.appendIncoming(it.toByteArray()) }
        return buf.text.value
    }

    @Test
    fun charactersSplitAcrossPacketsArriveWhole() {
        val text = "21 °C – café 📡 ok\n"
        for (size in 1..7) assertEquals(text, feed(text, size))
    }

    @Test
    fun bytesThatAreNotTextDoNotHoldUpWhatFollows() {
        val buf = SerialTextBuffer()
        buf.appendIncoming(byteArrayOf(0xFF.toByte()))
        buf.appendIncoming("a".toByteArray())
        buf.appendIncoming(byteArrayOf(0xC3.toByte())) // starts a character...
        buf.appendIncoming("b".toByteArray()) // ...that never comes
        assertEquals("\uFFFDa\uFFFDb", buf.text.value)
    }

    @Test
    fun clearingForgetsAHalfCharacter() {
        val buf = SerialTextBuffer()
        buf.appendIncoming(byteArrayOf(0xC3.toByte()))
        buf.clear()
        buf.appendIncoming("x".toByteArray())
        assertEquals("x", buf.text.value)
    }
}
