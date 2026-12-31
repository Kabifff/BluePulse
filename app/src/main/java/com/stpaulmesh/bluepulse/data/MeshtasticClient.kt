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
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import com.stpaulmesh.bluepulse.decoder.Meshtastic
import com.stpaulmesh.bluepulse.domain.MeshException
import com.stpaulmesh.bluepulse.domain.MeshLink
import com.stpaulmesh.bluepulse.domain.MeshNodeList
import com.stpaulmesh.bluepulse.domain.MeshNodeReader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Connects to a Meshtastic node just long enough to read its node list. A node talks to one phone app at a
 * time, so staying connected would keep the Meshtastic app out.
 */
@SuppressLint("MissingPermission")
class MeshtasticClient(private val context: Context) {
    private val manager = context.getSystemService(BluetoothManager::class.java)

    suspend fun readNodes(address: String, onCount: (Int) -> Unit): MeshNodeList {
        val adapter = manager?.adapter?.takeIf { it.isEnabled } ?: throw MeshException("Bluetooth is off.")
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: throw MeshException("Invalid address: $address")
        // Android shares one link between apps, so ours would read what's meant for the Meshtastic app.
        // Our own last connection can take a moment to go away.
        withTimeoutOrNull(IN_USE_WAIT_MS) { while (inUse(address)) delay(250) } ?: throw MeshException(MeshNodeReader.IN_USE)

        val pairedBefore = device.bondState == BluetoothDevice.BOND_BONDED
        return try {
            readOnce(device, onCount)
        } catch (e: LinkLost) {
            // Some phones drop the link the moment pairing succeeds.
            if (pairedBefore || !pairingFinished(device)) throw MeshException(e.text)
            try {
                readOnce(device, onCount)
            } catch (again: LinkLost) {
                throw MeshException(again.text)
            }
        }
    }

    private fun inUse(address: String): Boolean =
        runCatching { manager?.getConnectedDevices(BluetoothProfile.GATT).orEmpty().any { it.address == address } }.getOrDefault(false)

    private suspend fun readOnce(device: BluetoothDevice, onCount: (Int) -> Unit): MeshNodeList {
        val connection = Connection(device)
        return try {
            connection.open()
            MeshNodeReader.read(connection, onCount = onCount)
        } finally {
            withContext(NonCancellable) { connection.close() }
        }
    }

    private class LinkLost(val text: String) : Exception(text)

    private inner class Connection(private val device: BluetoothDevice) : MeshLink {
        private var gatt: BluetoothGatt? = null
        private lateinit var toRadio: BluetoothGattCharacteristic
        private lateinit var fromRadio: BluetoothGattCharacteristic
        private val gone = CompletableDeferred<Unit>()
        private val lock = Any()
        /** The step that's waiting for Android's answer, and what it was. A late answer to an older step is ignored. */
        private var waiting: Pair<Step, CompletableDeferred<Result>>? = null

        suspend fun open() {
            val connected = step(Step.CONNECT, CONNECT_MS) {
                gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                gatt != null
            }
            if (connected?.status != BluetoothGatt.GATT_SUCCESS) {
                throw LinkLost("Couldn't connect to the node. Move closer, and make sure no other phone is connected to it.")
            }
            step(Step.MTU, STEP_MS) { gatt?.requestMtu(512) == true } // faster, but not needed
            if (step(Step.SERVICES, SERVICES_MS) { gatt?.discoverServices() == true }?.status != BluetoothGatt.GATT_SUCCESS) throw lost()
            val service = gatt?.getService(UUID.fromString(Meshtastic.SERVICE))
            toRadio = service?.getCharacteristic(UUID.fromString(Meshtastic.TO_RADIO)) ?: throw MeshException(NOT_A_NODE)
            fromRadio = service.getCharacteristic(UUID.fromString(Meshtastic.FROM_RADIO)) ?: throw MeshException(NOT_A_NODE)
        }

        /** The first thing that needs pairing, so it can take as long as typing a PIN does. */
        override suspend fun write(bytes: ByteArray) {
            if (writeOnce(bytes) == BluetoothGatt.GATT_SUCCESS) return
            if (!pairingFinished(device)) throw MeshException(NOT_PAIRED)
            if (writeOnce(bytes) != BluetoothGatt.GATT_SUCCESS) throw lost()
        }

        @Suppress("DEPRECATION")
        private suspend fun writeOnce(bytes: ByteArray): Int = step(Step.WRITE, PAIRING_MS) {
            val g = gatt ?: return@step false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(toRadio, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
            } else {
                toRadio.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                toRadio.value = bytes
                g.writeCharacteristic(toRadio)
            }
        }?.status ?: -1

        override suspend fun read(): ByteArray {
            val result = step(Step.READ, READ_MS) { gatt?.readCharacteristic(fromRadio) == true }
            if (result?.status != BluetoothGatt.GATT_SUCCESS) throw lost()
            return result.value
        }

        suspend fun close() {
            val g = gatt ?: return
            if (!gone.isCompleted) {
                runCatching { g.disconnect() }
                withTimeoutOrNull(2_000) { gone.await() }
            }
            runCatching { g.close() }
            gatt = null
        }

        private fun lost() = LinkLost("Lost the connection to the node. Move closer and try again.")

        /** Starts one step and waits for its callback. Null if it couldn't start or took too long. */
        private suspend fun step(kind: Step, timeoutMs: Long, start: () -> Boolean): Result? {
            if (gone.isCompleted) throw lost()
            val done = CompletableDeferred<Result>()
            synchronized(lock) { waiting = kind to done }
            if (!runCatching(start).getOrDefault(false)) return null
            val result = withTimeoutOrNull(timeoutMs) { done.await() }
            if (result?.status == DISCONNECTED && kind != Step.CONNECT) throw lost()
            return result
        }

        private fun answer(kind: Step?, result: Result) {
            val done = synchronized(lock) { waiting?.takeIf { kind == null || it.first == kind }?.second }
            done?.complete(result)
        }

        private val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) answer(Step.CONNECT, Result(status))
                if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    gone.complete(Unit)
                    answer(null, Result(DISCONNECTED))
                }
            }

            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = answer(Step.MTU, Result(status))
            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = answer(Step.SERVICES, Result(status))
            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = answer(Step.WRITE, Result(status))
            override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) =
                answer(Step.READ, Result(status, value))

            @Deprecated("Used on Android 12 and older")
            @Suppress("DEPRECATION")
            override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) answer(Step.READ, Result(status, c.value?.copyOf() ?: ByteArray(0)))
            }
        }
    }

    private enum class Step { CONNECT, MTU, SERVICES, WRITE, READ }
    private class Result(val status: Int, val value: ByteArray = ByteArray(0))

    /** Waits while the user is pairing. True once the phone and the node are paired. */
    private suspend fun pairingFinished(device: BluetoothDevice): Boolean {
        delay(500) // the new state can arrive just after the failure it caused
        withTimeoutOrNull(PAIRING_MS) { while (device.bondState == BluetoothDevice.BOND_BONDING) delay(250) }
        return device.bondState == BluetoothDevice.BOND_BONDED
    }

    private companion object {
        const val DISCONNECTED = -100
        const val IN_USE_WAIT_MS = 4_000L
        const val CONNECT_MS = 20_000L
        const val STEP_MS = 6_000L
        const val SERVICES_MS = 15_000L
        const val PAIRING_MS = 60_000L
        /** A busy node can hold a read for up to 20 seconds. */
        const val READ_MS = 25_000L
        const val NOT_A_NODE = "This device doesn't offer the Meshtastic connection."
        const val NOT_PAIRED = "The phone and the node aren't paired. Try again and enter the PIN from the node's screen. " +
            "Nodes without a screen usually use 123456."
    }
}
