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

import android.content.Context
import android.os.Environment
import com.stpaulmesh.bluepulse.data.DeviceRecord
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScanDataCsvExporter(private val context: Context) {

    fun exportToCsv(devices: List<DeviceRecord>): File? {
        return try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "blue_pulse_scan_$stamp.csv"
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
            dir.mkdirs()
            val file = File(dir, fileName)
            val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

            FileWriter(file).use { writer ->
                writer.append("MAC_Address,Name,RSSI_dBm,Est_Distance_m,Tx_Power,Tracker_Type,Trusted,Times_Seen,Last_Seen,Raw_Advertisement_Hex\n")
                devices.forEach { d ->
                    writer.append(
                        listOf(
                            d.address,
                            d.name.orEmpty(),
                            d.rssi.toString(),
                            d.estimatedDistanceMeters.toString(),
                            d.txPower?.toString().orEmpty(),
                            d.trackerType.label,
                            d.isTrusted.toString(),
                            d.seenCount.toString(),
                            timeFmt.format(Date(d.lastSeenMs)),
                            d.rawHex
                        ).joinToString(",") { csvField(it) }
                    ).append("\n")
                }
            }
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun csvField(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' }) "\"" + value.replace("\"", "\"\"") + "\"" else value
}
