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
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import com.stpaulmesh.bluepulse.service.PhoneRinger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Cheap generic key finders ("iTag" style) use standard Bluetooth services, so Blue Pulse can
 * work them without the maker's app:
 * - Ring: Immediate Alert service (0x1802), Alert Level 0x2A06 = 2 (high), then 0 to stop.
 * - Beep when the phone walks away: Link Loss service (0x1803), Alert Level 2. The tag beeps by
 *   itself if the connection drops, so this only works while it stays connected.
 * - Ring the phone from the tag: most send a notification on 0xFFE1 (service 0xFFE0) when their
 *   button is pressed.
 * Key finders marked "watch" ([Favorite.watch]) stay connected while scanning runs.
 */
object KeyFinders {
    private val IMMEDIATE_ALERT = uuid16(0x1802)
    private val LINK_LOSS = uuid16(0x1803)
    private val ALERT_LEVEL = uuid16(0x2A06)
    private val BUTTON_SERVICE = uuid16(0xFFE0)
    private val BUTTON = uuid16(0xFFE1)
    private val CCCD = uuid16(0x2902)
    private const val ALERT_NONE: Byte = 0
    private const val ALERT_HIGH: Byte = 2
    const val RING_SECONDS = 10
    private const val RSSI_EVERY_MS = 2_000L
    private const val RECONNECT_AFTER_MS = 5_000L

    private lateinit var appContext: Context
    private lateinit var settings: SettingsStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val links = ConcurrentHashMap<String, Link>()
    @Volatile private var watching = false

    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    /** Key finders connected to Blue Pulse right now. */
    val connected: StateFlow<Set<String>> = _connected

    fun init(context: Context, settingsStore: SettingsStore) {
        appContext = context.applicationContext
        settings = settingsStore
    }

    /** Connects every watched key finder. Called when scanning starts. */
    fun startWatching() {
        if (!::settings.isInitialized) return
        watching = true
        settings.favorites.value.filter { it.value.owned && it.value.watch }.keys.forEach(::keep)
    }

    /** Lets go of every key finder, telling each not to beep first. Called when scanning stops. */
    fun stopWatching() {
        watching = false
        links.keys.toList().forEach(::forget)
    }

    fun setWatch(address: String, enabled: Boolean) {
        settings.setWatch(address, enabled)
        if (enabled && watching) keep(address) else if (!enabled) forget(address)
    }

    /** Disconnects [address], after asking it not to beep about it. */
    fun forget(address: String) {
        links.remove(address)?.close(silenceFirst = true)
    }

    private fun keep(address: String) {
        links.computeIfAbsent(address) { Link(it, keep = true) }.open()
    }

    /** Rings a key finder for [RING_SECONDS] seconds. Returns a short message for the user. */
    suspend fun ring(address: String): String {
        val kept = links[address]
        val link = kept ?: Link(address, keep = false).also { it.open() }
        var ringing = false
        try {
            if (withTimeoutOrNull(15_000) { link.ready.await() } != true) {
                return "The key finder didn't answer. Bring the phone closer, and check it isn't connected to another app."
            }
            val c = link.characteristic(IMMEDIATE_ALERT, ALERT_LEVEL)
                ?: return "This tag doesn't have the standard ring command. Use the arrow to find it."
            if (!link.write(c, ALERT_HIGH)) return "The key finder didn't take the ring command. Try again."
            ringing = true
            scope.launch {
                delay(RING_SECONDS * 1_000L)
                link.write(c, ALERT_NONE)
                if (kept == null) link.close(silenceFirst = false)
            }
            return "Ringing for $RING_SECONDS seconds."
        } finally {
            // Also when the caller was cancelled: a connection made only to ring must not stay open.
            if (!ringing && kept == null) link.close(silenceFirst = false)
        }
    }

    private fun setConnected(address: String, on: Boolean) =
        _connected.update { if (on) it + address else it - address }

    private fun nameOf(address: String): String = settings.favorite(address)?.nickname ?: "Your key finder"

    private fun uuid16(v: Int): UUID = UUID.fromString("0000%04X-0000-1000-8000-00805F9B34FB".format(v))

    private class PendingWrite(val target: UUID, val done: CompletableDeferred<Boolean>)

    @SuppressLint("MissingPermission")
    private class Link(val address: String, val keep: Boolean) : BluetoothGattCallback() {
        @Volatile private var gatt: BluetoothGatt? = null
        @Volatile private var closed = false
        @Volatile var ready = CompletableDeferred<Boolean>()
            private set
        private val opLock = Mutex()
        @Volatile private var pending: PendingWrite? = null
        private var rssiJob: Job? = null
        private var lastButtonMs = 0L

        @Synchronized
        fun open() {
            if (closed || gatt != null) return
            if (ready.isCompleted) ready = CompletableDeferred()
            val device = runCatching { ScanManager.bluetoothAdapter?.getRemoteDevice(address) }.getOrNull()
            // A watched tag waits in the background until it's in range (autoConnect); a ring connects now.
            gatt = runCatching { device?.connectGatt(appContext, keep, this, BluetoothDevice.TRANSPORT_LE) }.getOrNull()
            if (gatt == null) {
                ready.complete(false)
                reopenLater()
            }
        }

        /** A watched tag that's out of range, or Bluetooth being off: keeps trying while the scan runs. */
        private fun reopenLater() {
            if (keep && !closed) scope.launch {
                delay(RECONNECT_AFTER_MS)
                if (!closed && watching) open()
            }
        }

        fun characteristic(service: UUID, characteristic: UUID): BluetoothGattCharacteristic? =
            gatt?.getService(service)?.getCharacteristic(characteristic)

        suspend fun write(c: BluetoothGattCharacteristic, value: Byte): Boolean = op(c.uuid) { g ->
            val bytes = byteArrayOf(value)
            val p = c.properties
            val type = if (p and BluetoothGattCharacteristic.PROPERTY_WRITE == 0 &&
                p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
            ) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, bytes, type) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                c.writeType = type
                @Suppress("DEPRECATION")
                c.value = bytes
                @Suppress("DEPRECATION")
                g.writeCharacteristic(c)
            }
        }

        private suspend fun enableNotify(c: BluetoothGattCharacteristic): Boolean = op(CCCD) { g ->
            if (!g.setCharacteristicNotification(c, true)) return@op false
            val d = c.getDescriptor(CCCD) ?: return@op false
            val value = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0)
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(d, value) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                d.value = value
                @Suppress("DEPRECATION")
                g.writeDescriptor(d)
            }
        }

        /** Runs one GATT operation at a time and waits for Android to report it done. */
        private suspend fun op(target: UUID, start: (BluetoothGatt) -> Boolean): Boolean = opLock.withLock {
            val g = gatt ?: return false
            val done = CompletableDeferred<Boolean>()
            pending = PendingWrite(target, done)
            try {
                runCatching { start(g) }.getOrDefault(false) && withTimeoutOrNull(3_000) { done.await() } == true
            } finally {
                pending = null
            }
        }

        /** For a watched tag: beep on link loss, listen for the button, and report signal strength. */
        private suspend fun setUp() {
            characteristic(LINK_LOSS, ALERT_LEVEL)?.let { write(it, ALERT_HIGH) }
            characteristic(BUTTON_SERVICE, BUTTON)?.let { enableNotify(it) }
            rssiJob?.cancel()
            rssiJob = scope.launch {
                while (isActive && !closed) {
                    runCatching { gatt?.readRemoteRssi() }
                    delay(RSSI_EVERY_MS)
                }
            }
        }

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> if (!closed) runCatching { g.discoverServices() }
                BluetoothProfile.STATE_DISCONNECTED -> onDisconnected(g)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val ok = status == BluetoothGatt.GATT_SUCCESS
            if (ok) setConnected(address, true)
            ready.complete(ok)
            if (ok && keep && !closed) scope.launch { setUp() }
            // Without its services the link is no use. Dropping it lets a watched tag connect afresh.
            if (!ok) {
                runCatching { g.disconnect() }
                onDisconnected(g)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) =
            finish(c.uuid, status)

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) =
            finish(d.uuid, status)

        /** An answer that comes after its operation timed out must not count for the one running now. */
        private fun finish(target: UUID, status: Int) {
            pending?.takeIf { it.target == target }?.done?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (c.uuid == BUTTON) onButton()
        }

        @Deprecated("Used before Android 13")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (c.uuid == BUTTON) onButton()
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && !closed) ScanManager.reportLinkRssi(address, rssi)
        }

        private fun onButton() {
            val now = System.currentTimeMillis()
            if (now - lastButtonMs < 800) return // one press can arrive twice
            lastButtonMs = now
            PhoneRinger.toggle(appContext, nameOf(address))
        }

        @Synchronized
        private fun onDisconnected(g: BluetoothGatt) {
            runCatching { g.close() }
            if (gatt !== g) return
            gatt = null
            setConnected(address, false)
            rssiJob?.cancel()
            pending?.done?.complete(false)
            // Anyone waiting hears "no" now; anyone who asks later waits for the next connection.
            ready.complete(false)
            if (keep && !closed) ready = CompletableDeferred()
            reopenLater()
        }

        fun close(silenceFirst: Boolean) {
            closed = true
            rssiJob?.cancel()
            scope.launch {
                // A deliberate disconnect shouldn't set off the walk-away beep.
                if (silenceFirst) characteristic(LINK_LOSS, ALERT_LEVEL)?.let { write(it, ALERT_NONE) }
                synchronized(this@Link) {
                    gatt?.let { g ->
                        runCatching { g.disconnect() }
                        runCatching { g.close() }
                    }
                    gatt = null
                }
                setConnected(address, false)
            }
        }
    }
}
