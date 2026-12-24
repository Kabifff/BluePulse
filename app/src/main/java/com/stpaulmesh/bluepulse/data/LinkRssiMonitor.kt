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
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class LinkState { OFF, CONNECTING, CONNECTED, UNAVAILABLE }

/**
 * Reads a device's signal strength over a direct Bluetooth LE connection, a few times a second,
 * and feeds it to the finder through [ScanManager.reportLinkRssi]. If another app (like the Tile
 * app) already holds a connection, Android shares that link, so this works then too.
 */
class LinkRssiMonitor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(LinkState.OFF)
    val state: StateFlow<LinkState> = _state

    private var gatt: BluetoothGatt? = null
    private var pollJob: Job? = null
    private var retryJob: Job? = null
    @Volatile private var target: String? = null

    /** Whether Android reports [address] as connected over LE right now, by any app. */
    @SuppressLint("MissingPermission")
    fun isConnectedToPhone(address: String): Boolean = runCatching {
        context.getSystemService(BluetoothManager::class.java)
            ?.getConnectedDevices(BluetoothProfile.GATT)
            ?.any { it.address.equals(address, ignoreCase = true) } == true
    }.getOrDefault(false)

    @Synchronized
    fun start(address: String) {
        if (target == address && _state.value != LinkState.OFF) return
        stop()
        target = address
        connect(address)
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun connect(address: String) {
        val device = runCatching { ScanManager.bluetoothAdapter?.getRemoteDevice(address) }.getOrNull()
        if (device == null) {
            retryLater(address)
            return
        }
        _state.value = LinkState.CONNECTING
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> startPolling(address, g)
                    BluetoothProfile.STATE_DISCONNECTED -> onLost(address, g)
                }
            }

            override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS && target == address) ScanManager.reportLinkRssi(address, rssi)
            }
        }
        gatt = runCatching { device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) }.getOrNull()
        if (gatt == null) retryLater(address)
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun startPolling(address: String, g: BluetoothGatt) {
        if (target != address || gatt !== g) return // stopped, or on to another device, in the meantime
        _state.value = LinkState.CONNECTED
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                runCatching { g.readRemoteRssi() }
                delay(POLL_MS)
            }
        }
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun onLost(address: String, g: BluetoothGatt) {
        runCatching { g.close() }
        if (gatt !== g) return // an earlier connection, already replaced
        gatt = null
        pollJob?.cancel()
        if (target == address) retryLater(address)
    }

    /** Out of range, refused, or Bluetooth is off: tries again shortly while the finder is still open. */
    private fun retryLater(address: String) {
        _state.value = LinkState.UNAVAILABLE
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(RETRY_MS)
            retry(address)
        }
    }

    @Synchronized
    private fun retry(address: String) {
        if (target == address && gatt == null) connect(address)
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun stop() {
        target = null
        retryJob?.cancel()
        pollJob?.cancel()
        gatt?.let { g ->
            runCatching { g.disconnect() }
            runCatching { g.close() }
        }
        gatt = null
        _state.value = LinkState.OFF
    }

    private companion object {
        const val POLL_MS = 400L
        const val RETRY_MS = 3_000L
    }
}
