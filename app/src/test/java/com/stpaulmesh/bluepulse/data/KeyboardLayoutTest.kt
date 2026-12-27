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

import com.stpaulmesh.bluepulse.hid.HidReports
import com.stpaulmesh.bluepulse.hid.KeyStroke
import com.stpaulmesh.bluepulse.hid.KeyboardLayout
import com.stpaulmesh.bluepulse.hid.KeyboardLayout.Companion.ALTGR
import com.stpaulmesh.bluepulse.hid.KeyboardLayout.Companion.SHIFT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KeyboardLayoutTest {
    @Test
    fun usLayout() {
        val us = KeyboardLayout.US
        assertEquals(KeyStroke(0x04), us.keyFor('a'))
        assertEquals(KeyStroke(0x1D), us.keyFor('z'))
        assertEquals(KeyStroke(0x04, SHIFT), us.keyFor('A'))
        assertEquals(KeyStroke(0x1E), us.keyFor('1'))
        assertEquals(KeyStroke(0x27), us.keyFor('0'))
        assertEquals(KeyStroke(0x1E, SHIFT), us.keyFor('!'))
        assertEquals(KeyStroke(0x1F, SHIFT), us.keyFor('@'))
        assertEquals(KeyStroke(0x2C), us.keyFor(' '))
        assertEquals(KeyStroke(HidReports.KEY_ENTER), us.keyFor('\n'))
        assertEquals(KeyStroke(0x38, SHIFT), us.keyFor('?'))
        ((' '..'~') + '\n' + '\t').forEach { assertNotNull("char '$it'", us.keyFor(it)) }
    }

    @Test
    fun germanSwapsYAndZAndUsesAltGr() {
        val de = KeyboardLayout.DE
        assertEquals(KeyStroke(0x1D), de.keyFor('y')) // the US "z" key
        assertEquals(KeyStroke(0x1C), de.keyFor('z'))
        assertEquals(KeyStroke(0x14, ALTGR), de.keyFor('@')) // AltGr+Q
        assertEquals(KeyStroke(0x2D), de.keyFor('ß'))
        assertEquals(KeyStroke(0x24, SHIFT), de.keyFor('/'))
        assertEquals(KeyStroke(0x24, ALTGR), de.keyFor('{'))
    }

    @Test
    fun frenchAzerty() {
        val fr = KeyboardLayout.FR
        assertEquals(KeyStroke(0x14), fr.keyFor('a'))
        assertEquals(KeyStroke(0x04), fr.keyFor('q'))
        assertEquals(KeyStroke(0x1A), fr.keyFor('z'))
        assertEquals(KeyStroke(0x1D), fr.keyFor('w'))
        assertEquals(KeyStroke(0x33), fr.keyFor('m'))
        assertEquals(KeyStroke(0x10), fr.keyFor(','))
        assertEquals(KeyStroke(0x1E, SHIFT), fr.keyFor('1'))
        assertEquals(KeyStroke(0x1F), fr.keyFor('é'))
        assertEquals(KeyStroke(0x27, ALTGR), fr.keyFor('@'))
    }

    @Test
    fun ukAndSpanishAndItalian() {
        assertEquals(KeyStroke(0x34, SHIFT), KeyboardLayout.UK.keyFor('@'))
        assertEquals(KeyStroke(0x1F, SHIFT), KeyboardLayout.UK.keyFor('"'))
        assertEquals(KeyStroke(0x33), KeyboardLayout.ES.keyFor('ñ'))
        assertEquals(KeyStroke(0x1F, ALTGR), KeyboardLayout.ES.keyFor('@'))
        assertEquals(KeyStroke(0x33, ALTGR), KeyboardLayout.IT.keyFor('@'))
        assertEquals(KeyStroke(0x2F, SHIFT or ALTGR), KeyboardLayout.IT.keyFor('{'))
    }

    @Test
    fun everyLayoutTypesLettersDigitsAndCommonPunctuation() {
        val needed = ('a'..'z') + ('A'..'Z') + ('0'..'9') + " .,-!?\"'()/:;\n".toList() + '@'
        KeyboardLayout.entries.forEach { l ->
            needed.forEach { ch -> assert(l.keyFor(ch) != null) { "${l.name} can't type '$ch'" } }
        }
        assertNull(KeyboardLayout.US.keyFor('é'))
        assertEquals(KeyboardLayout.US, KeyboardLayout.fromName("nope"))
    }
}
