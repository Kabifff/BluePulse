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
import android.util.Log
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
                writer.append("MAC_Address,Name,Custom_Name,Radio,Maker,RSSI_dBm,Est_Distance_m,Tx_Power,Adv_Interval_ms,Beacon,Tracker_Type,Favorite,Trusted,Times_Seen,First_Seen,Last_Seen,Raw_Advertisement_Hex,Sensor\n")
                devices.forEach { d ->
                    writer.append(
                        listOf(
                            d.address,
                            d.name.orEmpty(),
                            d.nickname.orEmpty(),
                            d.kind.label,
                            d.companyName.orEmpty(),
                            d.rssi.toString(),
                            d.estimatedDistanceMeters.toString(),
                            d.txPower?.toString().orEmpty(),
                            d.advIntervalMs?.toString().orEmpty(),
                            d.beacon?.let { b -> b.kind + " " + b.summary().joinToString("; ") { (k, v) -> "$k=$v" } }.orEmpty(),
                            d.trackerType.label,
                            d.isFavorite.toString(),
                            d.isTrusted.toString(),
                            d.seenCount.toString(),
                            timeFmt.format(Date(d.firstSeenMs)),
                            timeFmt.format(Date(d.lastSeenMs)),
                            d.rawHex,
                            // Always °C with a decimal point, so files from different phones compare.
                            d.sensor?.let { s -> s.title + " " + s.values.joinToString("; ") { "${it.label}=${it.format(false, locale = Locale.US)}" } }?.trim().orEmpty()
                        ).joinToString(",") { csvField(it) }
                    ).append("\n")
                }
            }
            file
        } catch (e: Exception) {
            Log.w("ScanDataCsvExporter", "Couldn't write the scan log", e)
            null
        }
    }

    internal companion object {
        /**
         * Quotes a field where CSV needs it. Device names come from anyone in radio range, and a spreadsheet
         * runs text that starts with = + - or @ as a formula, so such text gets a leading apostrophe.
         * Numbers, like a signal strength of -70, stay as they are.
         */
        fun csvField(value: String): String {
            val formula = value.firstOrNull()?.let { it in "=+-@\t\r" } == true && value.toDoubleOrNull() == null
            val safe = if (formula) "'$value" else value
            return if (safe.any { it in ",\"\n\r" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
        }
    }
}
