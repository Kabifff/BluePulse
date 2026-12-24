/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.export

import com.stpaulmesh.bluepulse.export.ScanDataCsvExporter.Companion.csvField
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvFieldTest {
    @Test
    fun ordinaryTextAndNumbersAreUntouched() {
        assertEquals("Heltec V4", csvField("Heltec V4"))
        assertEquals("-70", csvField("-70"))
        assertEquals("0.5", csvField("0.5"))
        assertEquals("", csvField(""))
    }

    @Test
    fun separatorsQuotesAndLineBreaksAreQuoted() {
        assertEquals("\"a,b\"", csvField("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", csvField("say \"hi\""))
        assertEquals("\"a\nb\"", csvField("a\nb"))
        assertEquals("\"a\rb\"", csvField("a\rb"))
    }

    @Test
    fun aDeviceNameCannotBecomeAFormula() {
        assertEquals("'=1+1", csvField("=1+1"))
        assertEquals("'@SUM(A1)", csvField("@SUM(A1)"))
        assertEquals("'-cmd", csvField("-cmd"))
        assertEquals("\"'=HYPERLINK(\"\"http://x\"\",\"\"y\"\")\"", csvField("=HYPERLINK(\"http://x\",\"y\")"))
    }
}
