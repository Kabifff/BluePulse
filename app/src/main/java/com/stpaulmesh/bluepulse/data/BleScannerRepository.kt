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

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

class BleScannerRepository(
    private val bluetoothAdapter: BluetoothAdapter?
) {
    private val scanner: BluetoothLeScanner?
        get() = bluetoothAdapter?.bluetoothLeScanner

    @SuppressLint("MissingPermission")
    fun startScan(): Flow<ScanResult> = callbackFlow {
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                trySend(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { trySend(it) }
            }

            override fun onScanFailed(errorCode: Int) {
                close(Exception(scanErrorText(errorCode)))
            }
        }

        val activeScanner = scanner
        if (activeScanner == null || bluetoothAdapter?.isEnabled != true) {
            close(Exception("Bluetooth is off or this device has no Bluetooth LE radio."))
            return@callbackFlow
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0)
            .build()
        activeScanner.startScan(null, settings, callback)

        awaitClose {
            runCatching { activeScanner.stopScan(callback) }
        }
    }.buffer(BUFFERED_RESULTS, BufferOverflow.DROP_OLDEST)

    private fun scanErrorText(code: Int): String = when (code) {
        ScanCallback.SCAN_FAILED_ALREADY_STARTED -> "A scan is already running."
        ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED ->
            "Android refused the scan (too many scans started in 30 seconds). Wait a moment and try again."
        ScanCallback.SCAN_FAILED_FEATURE_UNSUPPORTED -> "This phone does not support that scan mode."
        ScanCallback.SCAN_FAILED_INTERNAL_ERROR -> "The Bluetooth stack reported an internal error."
        else -> "Scan failed with code $code"
    }

    private companion object {
        /**
         * Room for a few seconds in a crowded place. The default (64) overflows while the app is busy,
         * and packets lost here look like radio interference to the reception meter.
         */
        const val BUFFERED_RESULTS = 2_048
    }
}
