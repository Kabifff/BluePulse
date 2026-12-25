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

/** A key press: the HID usage code of the key, and the modifier keys held with it. */
data class KeyStroke(val code: Int, val modifiers: Int = 0)

/**
 * Keyboard layouts of the computer being typed on. A Bluetooth keyboard sends key positions,
 * not letters, and the computer turns them into characters with its own layout, so typing
 * "z" on a German computer needs the key a US keyboard calls "y".
 *
 * Accents that need a dead key (like ^ then e on a French keyboard) are left out; those
 * characters are skipped.
 */
enum class KeyboardLayout(val label: String) {
    US("English (US)"),
    UK("English (UK)"),
    DE("German (QWERTZ)"),
    FR("French (AZERTY)"),
    ES("Spanish"),
    IT("Italian");

    private val map: Map<Char, KeyStroke> by lazy { build(this) }

    /** The key for [ch], or null when this layout can't type it directly. */
    fun keyFor(ch: Char): KeyStroke? = map[ch]

    companion object {
        const val SHIFT = 0x02
        /** Right Alt, which ISO layouts call AltGr. */
        const val ALTGR = 0x40

        fun fromName(name: String?): KeyboardLayout = entries.firstOrNull { it.name == name } ?: US

        // Key positions (HID usages) named after the US key in that spot.
        private const val K1 = 0x1E
        private const val MINUS = 0x2D
        private const val EQUAL = 0x2E
        private const val LBRACKET = 0x2F
        private const val RBRACKET = 0x30
        private const val BACKSLASH = 0x31
        /** The ISO key left of Enter (# on UK keyboards). */
        private const val ISO_HASH = 0x32
        private const val SEMICOLON = 0x33
        private const val QUOTE = 0x34
        private const val GRAVE = 0x35
        private const val COMMA = 0x36
        private const val PERIOD = 0x37
        private const val SLASH = 0x38
        /** The ISO key right of left Shift (< > on most European keyboards). */
        private const val ISO_LESS = 0x64

        private fun letter(c: Char) = 0x04 + (c - 'a')

        private class Builder {
            val m = HashMap<Char, KeyStroke>()

            /** Characters [plain], [shift], [altGr] and [shiftAltGr] on one key; null where there are none. */
            fun key(code: Int, plain: Char?, shift: Char? = null, altGr: Char? = null, shiftAltGr: Char? = null) {
                plain?.let { m.putIfAbsent(it, KeyStroke(code)) }
                shift?.let { m.putIfAbsent(it, KeyStroke(code, SHIFT)) }
                altGr?.let { m.putIfAbsent(it, KeyStroke(code, ALTGR)) }
                shiftAltGr?.let { m.putIfAbsent(it, KeyStroke(code, SHIFT or ALTGR)) }
            }

            /** The ten number-row keys, 1 to 0. */
            fun numberRow(plain: String, shift: String, altGr: String = "          ") {
                for (i in 0 until 10) {
                    key(K1 + i, plain[i].orNull(), shift[i].orNull(), altGr[i].orNull())
                }
            }

            /** Letter keys: [letters] says which letter sits on each US letter position a..z. */
            fun letters(letters: String = "abcdefghijklmnopqrstuvwxyz") {
                letters.forEachIndexed { i, c ->
                    if (c != ' ') key(0x04 + i, c, c.uppercaseChar())
                }
            }
        }

        private fun Char.orNull(): Char? = if (this == ' ') null else this

        private fun build(layout: KeyboardLayout): Map<Char, KeyStroke> {
            val b = Builder()
            b.key(0x2C, ' ')
            b.key(0x28, '\n')
            b.key(0x2B, '\t')
            when (layout) {
                US -> {
                    b.letters()
                    b.numberRow("1234567890", "!@#$%^&*()")
                    b.key(MINUS, '-', '_'); b.key(EQUAL, '=', '+')
                    b.key(LBRACKET, '[', '{'); b.key(RBRACKET, ']', '}'); b.key(BACKSLASH, '\\', '|')
                    b.key(SEMICOLON, ';', ':'); b.key(QUOTE, '\'', '"'); b.key(GRAVE, '`', '~')
                    b.key(COMMA, ',', '<'); b.key(PERIOD, '.', '>'); b.key(SLASH, '/', '?')
                }
                UK -> {
                    b.letters()
                    b.numberRow("1234567890", "!\"£$%^&*()", "   €      ")
                    b.key(MINUS, '-', '_'); b.key(EQUAL, '=', '+')
                    b.key(LBRACKET, '[', '{'); b.key(RBRACKET, ']', '}'); b.key(ISO_HASH, '#', '~')
                    b.key(SEMICOLON, ';', ':'); b.key(QUOTE, '\'', '@'); b.key(GRAVE, '`', '¬')
                    b.key(COMMA, ',', '<'); b.key(PERIOD, '.', '>'); b.key(SLASH, '/', '?')
                    b.key(ISO_LESS, '\\', '|')
                }
                DE -> {
                    b.letters("abcdefghijklmnopqrstuvwxzy")
                    b.numberRow("1234567890", "!\"§$%&/()=", " ²³   {[]}")
                    b.key(letter('q'), null, altGr = '@')
                    b.key(letter('e'), null, altGr = '€')
                    b.key(letter('m'), null, altGr = 'µ')
                    b.key(MINUS, 'ß', '?', '\\')
                    b.key(LBRACKET, 'ü', 'Ü'); b.key(RBRACKET, '+', '*', '~')
                    b.key(ISO_HASH, '#', '\'')
                    b.key(SEMICOLON, 'ö', 'Ö'); b.key(QUOTE, 'ä', 'Ä'); b.key(GRAVE, null, '°')
                    b.key(COMMA, ',', ';'); b.key(PERIOD, '.', ':'); b.key(SLASH, '-', '_')
                    b.key(ISO_LESS, '<', '>', '|')
                }
                FR -> {
                    // AZERTY: A/Q and Z/W swap, M sits right of L, and the US M key types a comma.
                    b.letters("qbcdefghijkl noparstuvzxyw")
                    b.numberRow("&é\"'(-è_çà", "1234567890", "  #{[| \\^@")
                    b.key(letter('e'), null, altGr = '€')
                    b.key(MINUS, ')', '°', ']'); b.key(EQUAL, '=', '+', '}')
                    b.key(RBRACKET, '$', '£', '¤'); b.key(ISO_HASH, '*', 'µ')
                    b.key(SEMICOLON, 'm', 'M'); b.key(QUOTE, 'ù', '%'); b.key(GRAVE, '²')
                    b.key(letter('m'), ',', '?'); b.key(COMMA, ';', '.'); b.key(PERIOD, ':', '/'); b.key(SLASH, '!', '§')
                    b.key(ISO_LESS, '<', '>')
                }
                ES -> {
                    b.letters()
                    b.numberRow("1234567890", "!\"·$%&/()=", "|@#  ¬    ")
                    b.key(letter('e'), null, altGr = '€')
                    b.key(MINUS, '\'', '?'); b.key(EQUAL, '¡', '¿')
                    b.key(LBRACKET, null, altGr = '['); b.key(RBRACKET, '+', '*', ']')
                    b.key(ISO_HASH, 'ç', 'Ç', '}'); b.key(SEMICOLON, 'ñ', 'Ñ'); b.key(QUOTE, null, altGr = '{')
                    b.key(GRAVE, 'º', 'ª', '\\')
                    b.key(COMMA, ',', ';'); b.key(PERIOD, '.', ':'); b.key(SLASH, '-', '_')
                    b.key(ISO_LESS, '<', '>')
                }
                IT -> {
                    b.letters()
                    b.numberRow("1234567890", "!\"£$%&/()=")
                    b.key(letter('e'), null, altGr = '€')
                    b.key(MINUS, '\'', '?'); b.key(EQUAL, 'ì', '^')
                    b.key(LBRACKET, 'è', 'é', '[', '{'); b.key(RBRACKET, '+', '*', ']', '}')
                    b.key(ISO_HASH, 'ù', '§'); b.key(SEMICOLON, 'ò', 'ç', '@'); b.key(QUOTE, 'à', '°', '#')
                    b.key(GRAVE, '\\', '|')
                    b.key(COMMA, ',', ';'); b.key(PERIOD, '.', ':'); b.key(SLASH, '-', '_')
                    b.key(ISO_LESS, '<', '>')
                }
            }
            return b.m
        }
    }
}
