/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.hid

/**
 * HID report layout for Blue Pulse's combined keyboard + mouse + media-key device.
 * Report 1: keyboard (modifiers, reserved, 6 key codes). Report 2: mouse (buttons, x, y, wheel).
 * Report 3: consumer control (one 16-bit usage).
 */
object HidReports {
    const val ID_KEYBOARD = 1
    const val ID_MOUSE = 2
    const val ID_CONSUMER = 3

    const val MOD_SHIFT: Int = 0x02

    // Consumer-page usages
    const val PLAY_PAUSE = 0xCD
    const val NEXT_TRACK = 0xB5
    const val PREV_TRACK = 0xB6
    const val VOLUME_UP = 0xE9
    const val VOLUME_DOWN = 0xEA
    const val MUTE = 0xE2

    // Keyboard usages that aren't characters
    const val KEY_ENTER = 0x28
    const val KEY_ESCAPE = 0x29
    const val KEY_BACKSPACE = 0x2A
    const val KEY_TAB = 0x2B
    const val KEY_RIGHT = 0x4F
    const val KEY_LEFT = 0x50
    const val KEY_DOWN = 0x51
    const val KEY_UP = 0x52
    const val KEY_PAGE_UP = 0x4B
    const val KEY_PAGE_DOWN = 0x4E
    const val KEY_F5 = 0x3E

    val DESCRIPTOR: ByteArray = intArrayOf(
        // Keyboard
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, ID_KEYBOARD,
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
        0x95, 0x05, 0x75, 0x01, 0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x91, 0x02,
        0x95, 0x01, 0x75, 0x03, 0x91, 0x01,
        0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
        0xC0,
        // Mouse
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, ID_MOUSE, 0x09, 0x01, 0xA1, 0x00,
        0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
        0xC0, 0xC0,
        // Consumer control (media keys)
        0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, ID_CONSUMER,
        0x15, 0x00, 0x26, 0xFF, 0x03, 0x19, 0x00, 0x2A, 0xFF, 0x03, 0x75, 0x10, 0x95, 0x01, 0x81, 0x00,
        0xC0
    ).map { it.toByte() }.toByteArray()

    private const val UNSHIFTED = "abcdefghijklmnopqrstuvwxyz1234567890"
    private const val SHIFTED_DIGITS = "!@#$%^&*()"
    private val PUNCT = mapOf(
        ' ' to (0x2C to false), '\n' to (KEY_ENTER to false), '\t' to (KEY_TAB to false),
        '-' to (0x2D to false), '_' to (0x2D to true), '=' to (0x2E to false), '+' to (0x2E to true),
        '[' to (0x2F to false), '{' to (0x2F to true), ']' to (0x30 to false), '}' to (0x30 to true),
        '\\' to (0x31 to false), '|' to (0x31 to true), ';' to (0x33 to false), ':' to (0x33 to true),
        '\'' to (0x34 to false), '"' to (0x34 to true), '`' to (0x35 to false), '~' to (0x35 to true),
        ',' to (0x36 to false), '<' to (0x36 to true), '.' to (0x37 to false), '>' to (0x37 to true),
        '/' to (0x38 to false), '?' to (0x38 to true)
    )

    /** US-layout key code and whether Shift is needed, or null for characters a keyboard can't type. */
    fun keyFor(ch: Char): Pair<Int, Boolean>? {
        UNSHIFTED.indexOf(ch).takeIf { it >= 0 }?.let { return (0x04 + it) to false }
        if (ch in 'A'..'Z') return (0x04 + (ch - 'A')) to true
        SHIFTED_DIGITS.indexOf(ch).takeIf { it >= 0 }?.let { return (0x1E + it) to true }
        return PUNCT[ch]
    }

    fun keyboardReport(keyCode: Int, modifiers: Int = 0): ByteArray =
        byteArrayOf(modifiers.toByte(), 0, keyCode.toByte(), 0, 0, 0, 0, 0)

    val KEYBOARD_RELEASE = ByteArray(8)

    fun mouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int = 0): ByteArray = byteArrayOf(
        (buttons and 0x07).toByte(),
        dx.coerceIn(-127, 127).toByte(),
        dy.coerceIn(-127, 127).toByte(),
        wheel.coerceIn(-127, 127).toByte()
    )

    fun consumerReport(usage: Int): ByteArray = byteArrayOf((usage and 0xFF).toByte(), ((usage shr 8) and 0xFF).toByte())
}
