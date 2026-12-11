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
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import com.stpaulmesh.bluepulse.decoder.toHex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

enum class GattConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting…"),
    CONNECTED("Connected, discovering services…"),
    READY("Connected"),
    RECONNECTING("Link lost — reconnecting…"),
    FAILED("Connection failed")
}

class GattInspectorRepository(private val context: Context) {

    private val _gattServices = MutableStateFlow<List<BluetoothGattService>>(emptyList())
    val gattServices: StateFlow<List<BluetoothGattService>> = _gattServices

    private val _connectionState = MutableStateFlow(GattConnectionState.DISCONNECTED)
    val connectionState: StateFlow<GattConnectionState> = _connectionState

    /** Last read value per characteristic, keyed by "serviceUuid/characteristicUuid". */
    private val _values = MutableStateFlow<Map<String, String>>(emptyMap())
    val values: StateFlow<Map<String, String>> = _values

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private var bluetoothGatt: BluetoothGatt? = null
    private var userDisconnected = false
    private var autoReconnect = false
    var connectedAddress: String? = null
        private set

    @SuppressLint("MissingPermission")
    fun connectAndDiscover(address: String, bluetoothAdapter: BluetoothAdapter, autoReconnect: Boolean) {
        disconnect()
        userDisconnected = false
        this.autoReconnect = autoReconnect
        connectedAddress = address
        _gattServices.value = emptyList()
        _values.value = emptyMap()
        _message.value = null
        _connectionState.value = GattConnectionState.CONNECTING

        val device = runCatching { bluetoothAdapter.getRemoteDevice(address) }.getOrElse {
            _connectionState.value = GattConnectionState.FAILED
            _message.value = "Invalid address: $address"
            return
        }
        // autoConnect=true lets Android re-establish the link by itself if it drops.
        bluetoothGatt = device.connectGatt(context, autoReconnect, callback, BluetoothDevice.TRANSPORT_LE)
    }

    @SuppressLint("MissingPermission")
    fun read(characteristic: BluetoothGattCharacteristic) {
        val gatt = bluetoothGatt ?: return
        val ok = gatt.readCharacteristic(characteristic)
        if (!ok) _message.value = "Read request was rejected (device busy or not readable)."
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun write(characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        val gatt = bluetoothGatt ?: return
        val writeType = if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }
        val accepted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(characteristic, value, writeType) == BluetoothStatusCodes.SUCCESS
        } else {
            characteristic.writeType = writeType
            characteristic.value = value
            gatt.writeCharacteristic(characteristic)
        }
        _message.value = if (accepted) "Write sent: ${value.toHex()}" else "Write request was rejected."
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        userDisconnected = true
        bluetoothGatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        bluetoothGatt = null
        connectedAddress = null
        _connectionState.value = GattConnectionState.DISCONNECTED
    }

    private fun keyOf(c: BluetoothGattCharacteristic) = "${c.service?.uuid}/${c.uuid}"

    private val callback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    _connectionState.value = GattConnectionState.CONNECTED
                    gatt.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    when {
                        userDisconnected -> _connectionState.value = GattConnectionState.DISCONNECTED
                        autoReconnect -> {
                            _connectionState.value = GattConnectionState.RECONNECTING
                            runCatching { gatt.connect() }
                        }
                        else -> {
                            _connectionState.value =
                                if (status == BluetoothGatt.GATT_SUCCESS) GattConnectionState.DISCONNECTED
                                else GattConnectionState.FAILED
                            if (status != BluetoothGatt.GATT_SUCCESS) {
                                _message.value = "Link closed with status $status. The device may require pairing or be out of range."
                            }
                            runCatching { gatt.close() }
                            if (bluetoothGatt == gatt) bluetoothGatt = null
                        }
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                _gattServices.value = gatt.services
                _connectionState.value = GattConnectionState.READY
            } else {
                _message.value = "Service discovery failed (status $status)."
                _connectionState.value = GattConnectionState.FAILED
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            handleRead(characteristic, value, status)
        }

        @Deprecated("Used on Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                handleRead(characteristic, characteristic.value ?: ByteArray(0), status)
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            _message.value = if (status == BluetoothGatt.GATT_SUCCESS) {
                "Write confirmed on ${characteristic.uuid}"
            } else {
                "Write failed on ${characteristic.uuid} (status $status)"
            }
        }
    }

    private fun handleRead(characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
        val text = if (status == BluetoothGatt.GATT_SUCCESS) {
            val ascii = value.takeIf { v -> v.isNotEmpty() && v.all { it in 0x20..0x7E } }
                ?.let { " (\"${String(it, Charsets.US_ASCII)}\")" }.orEmpty()
            if (value.isEmpty()) "(empty)" else value.toHex() + ascii
        } else {
            "<read protected, status $status>"
        }
        _values.update { it + (keyOf(characteristic) to text) }
    }
}
