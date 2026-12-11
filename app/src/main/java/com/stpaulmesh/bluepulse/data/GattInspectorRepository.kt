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
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import com.stpaulmesh.bluepulse.decoder.GattValueDecoder
import com.stpaulmesh.bluepulse.decoder.toHex
import com.stpaulmesh.bluepulse.domain.AssignedNumbers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class GattConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting…"),
    CONNECTED("Connected, discovering services…"),
    READY("Connected"),
    RECONNECTING("Link lost — reconnecting…"),
    FAILED("Connection failed")
}

data class GattLogEntry(val time: String, val text: String)

/** A serial-over-BLE profile: write to [rx], receive notifications from [tx]. */
data class UartProfile(val name: String, val service: UUID, val rx: UUID, val tx: UUID)

val UART_PROFILES = listOf(
    UartProfile(
        "Nordic UART",
        UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E"),
        UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E"),
        UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
    ),
    UartProfile(
        "Microchip Transparent UART",
        UUID.fromString("49535343-FE7D-4AE5-8FA9-9FAFD205E455"),
        UUID.fromString("49535343-8841-43F4-A8D4-ECBE34729BB3"),
        UUID.fromString("49535343-1E4D-4BD9-BA61-23C647249616")
    ),
    UartProfile(
        "HM-10 / CC254x serial",
        UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB"),
        UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB"),
        UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB")
    )
)

private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

/**
 * One GATT connection. Android allows only one outstanding GATT operation at a time, so every
 * read, write, subscription and MTU request goes through a queue that waits for its callback.
 */
class GattInspectorRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opLock = Mutex()
    @Volatile private var pending: CompletableDeferred<Int>? = null

    private val _gattServices = MutableStateFlow<List<BluetoothGattService>>(emptyList())
    val gattServices: StateFlow<List<BluetoothGattService>> = _gattServices

    private val _connectionState = MutableStateFlow(GattConnectionState.DISCONNECTED)
    val connectionState: StateFlow<GattConnectionState> = _connectionState

    /** Last raw value per characteristic, keyed by "serviceUuid/characteristicUuid". */
    private val _values = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val values: StateFlow<Map<String, ByteArray>> = _values

    private val _notifying = MutableStateFlow<Set<String>>(emptySet())
    val notifying: StateFlow<Set<String>> = _notifying

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _log = MutableStateFlow<List<GattLogEntry>>(emptyList())
    val log: StateFlow<List<GattLogEntry>> = _log

    /** Device Information + battery, read automatically after connecting. */
    private val _summary = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val summary: StateFlow<List<Pair<String, String>>> = _summary

    private val _mtu = MutableStateFlow(23)
    val mtu: StateFlow<Int> = _mtu

    private val _uartProfile = MutableStateFlow<UartProfile?>(null)
    val uartProfile: StateFlow<UartProfile?> = _uartProfile
    private val _uartText = MutableStateFlow("")
    val uartText: StateFlow<String> = _uartText
    private val _uartLines = MutableSharedFlow<String>(extraBufferCapacity = 128)
    val uartLines: SharedFlow<String> = _uartLines
    private val uartLineBuffer = StringBuilder()
    @Volatile private var uartActive = false

    private var bluetoothGatt: BluetoothGatt? = null
    private var userDisconnected = false
    private var autoReconnect = false
    var connectedAddress: String? = null
        private set

    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @SuppressLint("MissingPermission")
    fun connectAndDiscover(address: String, bluetoothAdapter: BluetoothAdapter, autoReconnect: Boolean) {
        disconnect()
        userDisconnected = false
        this.autoReconnect = autoReconnect
        connectedAddress = address
        _gattServices.value = emptyList()
        _values.value = emptyMap()
        _notifying.value = emptySet()
        _summary.value = emptyList()
        _log.value = emptyList()
        _uartText.value = ""
        _uartProfile.value = null
        uartActive = false
        _message.value = null
        _mtu.value = 23
        _connectionState.value = GattConnectionState.CONNECTING
        log("Connecting to $address")

        val device = runCatching { bluetoothAdapter.getRemoteDevice(address) }.getOrElse {
            _connectionState.value = GattConnectionState.FAILED
            _message.value = "Invalid address: $address"
            return
        }
        // autoConnect=true lets Android re-establish the link by itself if it drops.
        bluetoothGatt = device.connectGatt(context, autoReconnect, callback, BluetoothDevice.TRANSPORT_LE)
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        userDisconnected = true
        uartActive = false
        pending?.complete(-3)
        bluetoothGatt?.let {
            runCatching { it.disconnect() }
            runCatching { it.close() }
        }
        bluetoothGatt = null
        connectedAddress = null
        _connectionState.value = GattConnectionState.DISCONNECTED
    }

    // ---------------------------------------------------------------- queued operations

    /** Runs one GATT operation and waits for its callback. Returns the GATT status, or negative on failure. */
    private suspend fun op(start: (BluetoothGatt) -> Boolean): Int = opLock.withLock {
        val gatt = bluetoothGatt ?: return -1
        val d = CompletableDeferred<Int>()
        pending = d
        val ok = runCatching { start(gatt) }.getOrDefault(false)
        if (!ok) {
            pending = null
            return -1
        }
        val status = withTimeoutOrNull(6_000) { d.await() } ?: -2
        pending = null
        status
    }

    private fun complete(status: Int) {
        pending?.complete(status)
    }

    @SuppressLint("MissingPermission")
    private suspend fun readNow(c: BluetoothGattCharacteristic): ByteArray? {
        val status = op { it.readCharacteristic(c) }
        if (status != BluetoothGatt.GATT_SUCCESS) return null
        return _values.value[keyOf(c)]
    }

    @SuppressLint("MissingPermission")
    fun read(c: BluetoothGattCharacteristic) {
        scope.launch {
            val status = op { it.readCharacteristic(c) }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _message.value = if (status == -2) "Read timed out." else "Read failed (status $status) — it may need pairing."
            }
        }
    }

    fun write(c: BluetoothGattCharacteristic, value: ByteArray) {
        scope.launch {
            val status = writeNow(c, value)
            _message.value = if (status == BluetoothGatt.GATT_SUCCESS) "Write confirmed: ${value.toHex()}"
            else "Write failed (status $status)."
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private suspend fun writeNow(c: BluetoothGattCharacteristic, value: ByteArray, preferNoResponse: Boolean = false): Int {
        val canWrite = c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
        val canNoResp = c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
        val writeType = if ((preferNoResponse && canNoResp) || !canWrite) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        log("Write ${shortName(c)}: ${value.toHex()}")
        return op { gatt ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(c, value, writeType) == BluetoothStatusCodes.SUCCESS
            } else {
                c.writeType = writeType
                c.value = value
                gatt.writeCharacteristic(c)
            }
        }
    }

    fun setNotify(c: BluetoothGattCharacteristic, enable: Boolean) {
        scope.launch { setNotifyNow(c, enable) }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private suspend fun setNotifyNow(c: BluetoothGattCharacteristic, enable: Boolean): Boolean {
        val gatt = bluetoothGatt ?: return false
        if (!gatt.setCharacteristicNotification(c, enable)) {
            _message.value = "Android refused the subscription."
            return false
        }
        val descriptor = c.getDescriptor(CCCD)
        if (descriptor != null) {
            val value = when {
                !enable -> BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
                c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                else -> BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            }
            val status = op { g ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
                } else {
                    descriptor.value = value
                    g.writeDescriptor(descriptor)
                }
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _message.value = "Couldn't ${if (enable) "subscribe" else "unsubscribe"} (status $status)."
                return false
            }
        }
        _notifying.update { if (enable) it + keyOf(c) else it - keyOf(c) }
        log("${if (enable) "Subscribed to" else "Unsubscribed from"} ${shortName(c)}")
        return true
    }

    // ---------------------------------------------------------------- UART terminal

    fun startUart() {
        val profile = _uartProfile.value ?: return
        val tx = findCharacteristic(profile.service, profile.tx) ?: return
        scope.launch {
            if (setNotifyNow(tx, true)) {
                uartActive = true
                appendUart("— ${profile.name} connected —\n")
            }
        }
    }

    fun sendUart(text: String) {
        val profile = _uartProfile.value ?: return
        val rx = findCharacteristic(profile.service, profile.rx) ?: return
        val bytes = text.toByteArray(Charsets.UTF_8)
        scope.launch {
            val chunk = (_mtu.value - 3).coerceAtLeast(20)
            var i = 0
            while (i < bytes.size) {
                val part = bytes.copyOfRange(i, minOf(bytes.size, i + chunk))
                val status = writeNow(rx, part, preferNoResponse = true)
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    _message.value = "Send failed (status $status)."
                    return@launch
                }
                i += chunk
            }
        }
    }

    fun clearUart() {
        _uartText.value = ""
    }

    private fun appendUart(s: String) {
        _uartText.update { (it + s).takeLast(20_000) }
    }

    private fun onUartData(value: ByteArray) {
        val text = String(value, Charsets.UTF_8)
        appendUart(text)
        synchronized(uartLineBuffer) {
            uartLineBuffer.append(text)
            var nl = uartLineBuffer.indexOf("\n")
            while (nl >= 0) {
                val line = uartLineBuffer.substring(0, nl).trimEnd('\r')
                uartLineBuffer.delete(0, nl + 1)
                _uartLines.tryEmit(line)
                nl = uartLineBuffer.indexOf("\n")
            }
            if (uartLineBuffer.length > 4_096) uartLineBuffer.setLength(0)
        }
    }

    // ---------------------------------------------------------------- after connecting

    @SuppressLint("MissingPermission")
    private fun afterDiscovery() {
        scope.launch {
            val mtuStatus = op { it.requestMtu(517) }
            if (mtuStatus == BluetoothGatt.GATT_SUCCESS) log("MTU ${_mtu.value}")

            val wanted = listOf(
                "2A00" to "Device name", "2A29" to "Manufacturer", "2A24" to "Model", "2A25" to "Serial number",
                "2A27" to "Hardware", "2A26" to "Firmware", "2A28" to "Software", "2A01" to "Appearance", "2A19" to "Battery"
            )
            val found = mutableListOf<Pair<String, String>>()
            for ((id, label) in wanted) {
                val c = _gattServices.value.asSequence().flatMap { it.characteristics.asSequence() }
                    .firstOrNull { GattValueDecoder.shortId(it.uuid.toString()) == id && it.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0 }
                    ?: continue
                val v = readNow(c) ?: continue
                val text = GattValueDecoder.decodeKnown(c.uuid.toString(), v) ?: v.toHex()
                found.add(label to text)
                _summary.value = found.toList()
            }
            _uartProfile.value = UART_PROFILES.firstOrNull { p -> findCharacteristic(p.service, p.rx) != null && findCharacteristic(p.service, p.tx) != null }
        }
    }

    private fun findCharacteristic(service: UUID, characteristic: UUID): BluetoothGattCharacteristic? =
        _gattServices.value.firstOrNull { it.uuid == service }?.getCharacteristic(characteristic)

    private fun keyOf(c: BluetoothGattCharacteristic) = "${c.service?.uuid}/${c.uuid}"

    private fun shortName(c: BluetoothGattCharacteristic): String =
        AssignedNumbers.characteristic(c.uuid.toString()) ?: GattValueDecoder.shortId(c.uuid.toString())

    private fun log(text: String) {
        val entry = GattLogEntry(timeFmt.format(Date()), text)
        _log.update { (it + entry).takeLast(300) }
    }

    private fun storeValue(c: BluetoothGattCharacteristic, value: ByteArray) {
        _values.update { it + (keyOf(c) to value) }
    }

    private val callback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    _connectionState.value = GattConnectionState.CONNECTED
                    log("Connected")
                    gatt.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    complete(-3)
                    log("Disconnected (status $status)")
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
                log("Discovered ${gatt.services.size} services")
                afterDiscovery()
            } else {
                _message.value = "Service discovery failed (status $status)."
                _connectionState.value = GattConnectionState.FAILED
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) _mtu.value = mtu
            complete(status)
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                storeValue(characteristic, value)
                log("Read ${shortName(characteristic)}: ${value.toHex()}")
            } else {
                log("Read ${shortName(characteristic)} failed, status $status")
            }
            complete(status)
        }

        @Deprecated("Used on Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                onCharacteristicRead(gatt, characteristic, characteristic.value ?: ByteArray(0), status)
            }
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            complete(status)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            complete(status)
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            storeValue(characteristic, value)
            val profile = _uartProfile.value
            if (uartActive && profile != null && characteristic.uuid == profile.tx) {
                onUartData(value)
            } else {
                val decoded = GattValueDecoder.decodeKnown(characteristic.uuid.toString(), value)
                log("Notify ${shortName(characteristic)}: ${decoded ?: value.toHex()}")
            }
        }

        @Deprecated("Used on Android 12 and older")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                onCharacteristicChanged(gatt, characteristic, characteristic.value ?: ByteArray(0))
            }
        }
    }
}
