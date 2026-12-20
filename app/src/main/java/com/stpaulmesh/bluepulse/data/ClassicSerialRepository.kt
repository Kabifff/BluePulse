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
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.UUID

enum class SerialState(val label: String) {
    IDLE("Not connected"),
    CONNECTING("Connecting…"),
    CONNECTED("Connected"),
    FAILED("Connection failed"),
    CLOSED("Disconnected")
}

/**
 * Serial Port Profile (RFCOMM) terminal for classic Bluetooth modules such as HC-05 / HC-06,
 * ESP32 BluetoothSerial, OBD-II adapters and GPS receivers. The device must be paired first.
 */
class ClassicSerialRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: BluetoothSocket? = null
    private var readJob: Job? = null

    val buffer = SerialTextBuffer()

    private val _state = MutableStateFlow(SerialState.IDLE)
    val state: StateFlow<SerialState> = _state

    @Volatile var connectedAddress: String? = null
        private set

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        if (connectedAddress == address && _state.value == SerialState.CONNECTED) return
        disconnect()
        connectedAddress = address
        _state.value = SerialState.CONNECTING
        readJob = scope.launch {
            val adapter = ScanManager.bluetoothAdapter
            val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull()
            if (device == null) {
                fail("This device isn't available.")
                return@launch
            }
            runCatching { adapter?.cancelDiscovery() } // discovery slows RFCOMM connects down a lot
            val s = openSocket { device.createRfcommSocketToServiceRecord(SPP_UUID) }
                ?: openSocket { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) }
                // Some cheap modules only answer on channel 1 without an SDP record.
                ?: openSocket {
                    device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                        .invoke(device, 1) as BluetoothSocket
                }
            if (s == null) {
                fail("Couldn't open a serial connection. Is the device paired, powered and not connected to another phone?")
                return@launch
            }
            socket = s
            _state.value = SerialState.CONNECTED
            buffer.appendLocal("— Serial (SPP) connected —")
            val input = s.inputStream
            val bytes = ByteArray(1024)
            try {
                while (isActive) {
                    val n = input.read(bytes)
                    if (n < 0) break
                    if (n > 0) buffer.appendIncoming(bytes.copyOf(n))
                }
            } catch (_: IOException) {
                // socket closed
            }
            if (socket === s) {
                buffer.appendLocal("— Disconnected —")
                _state.value = SerialState.CLOSED
                closeQuietly()
            }
        }
    }

    @SuppressLint("MissingPermission") // only reached after the UI obtained BLUETOOTH_CONNECT
    private fun openSocket(create: () -> BluetoothSocket): BluetoothSocket? {
        val s = runCatching(create).getOrNull() ?: return null
        return try {
            s.connect()
            s
        } catch (_: Exception) {
            runCatching { s.close() }
            null
        }
    }

    private fun fail(message: String) {
        buffer.appendLocal("— $message —")
        _state.value = SerialState.FAILED
    }

    fun send(bytes: ByteArray): Boolean {
        val s = socket ?: return false
        scope.launch {
            try {
                s.outputStream.write(bytes)
                s.outputStream.flush()
            } catch (_: IOException) {
                buffer.appendLocal("— Send failed —")
            }
        }
        return true
    }

    fun disconnect() {
        readJob?.cancel()
        readJob = null
        closeQuietly()
        if (_state.value == SerialState.CONNECTED || _state.value == SerialState.CONNECTING) _state.value = SerialState.CLOSED
        connectedAddress = null
    }

    private fun closeQuietly() {
        runCatching { socket?.close() }
        socket = null
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
