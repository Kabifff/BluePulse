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

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stpaulmesh.bluepulse.decoder.Meshtastic
import com.stpaulmesh.bluepulse.decoder.hexToBytesOrNull
import com.stpaulmesh.bluepulse.domain.MeshException
import com.stpaulmesh.bluepulse.domain.MeshNodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowBluetoothGatt
import java.util.UUID
import kotlin.concurrent.thread

/** The connection to a node, against a made-up one that answers from another thread, as Android does. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], shadows = [MeshtasticClientTest.FakeNodeGatt::class])
class MeshtasticClientTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val manager get() = context.getSystemService(BluetoothManager::class.java)
    private val address = "DC:54:75:6E:11:2A"
    private val device: BluetoothDevice get() = manager.adapter.getRemoteDevice(address)

    @Before fun setUp() {
        Node.reset()
        Node.device = device
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(manager.adapter).setEnabled(true)
        shadowOf(device).setGattConnectionInterceptor { gatt ->
            Node.connections++
            later { gatt.shadow.gattCallback.onConnectionStateChange(gatt, Node.connectStatus, if (Node.connectStatus == 0) 2 else 0) }
        }
    }

    private fun read() = runBlocking(Dispatchers.IO) { withTimeout(30_000) { MeshtasticClient(context).readNodes(address) {} } }
    private fun failure() = assertThrows(MeshException::class.java) { read() }.message

    @Test fun readsTheListAndLeavesTheMessages() {
        val list = read()
        assertEquals("Base Station", list.own!!.longName)
        assertEquals(1, list.others.size)
        assertArrayEquals(Meshtastic.requestNodes(), Node.written)
        assertEquals("the waiting message is still there", 1, Node.waiting.size)
        assertEquals("disconnected and closed", listOf("disconnect", "close"), Node.ending)
    }

    /** The write fails until the user has typed the PIN. */
    @Test fun waitsForPairing() {
        Node.beforeWrite = { attempt ->
            if (attempt == 1) {
                shadowOf(device).setBondState(BluetoothDevice.BOND_BONDING)
                thread { Thread.sleep(1_200); shadowOf(device).setBondState(BluetoothDevice.BOND_BONDED) }
                BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION
            } else 0
        }
        assertEquals("Base Station", read().own!!.longName)
        assertEquals(1, Node.connections)
    }

    @Test fun connectsAgainWhenPairingDropsTheLink() {
        Node.beforeWrite = { attempt ->
            if (attempt == 1) { shadowOf(device).setBondState(BluetoothDevice.BOND_BONDED); null } else 0
        }
        assertEquals("Base Station", read().own!!.longName)
        assertEquals(2, Node.connections)
    }

    @Test fun saysWhenPairingFailed() {
        Node.beforeWrite = { BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION }
        assertTrue(failure()!!.contains("aren't paired"))
        assertEquals("close", Node.ending.last())
    }

    @Test fun keepsOutWhileAnotherAppIsConnected() {
        shadowOf(manager).addDevice(BluetoothProfile.GATT, BluetoothProfile.STATE_CONNECTED, device)
        assertEquals(MeshNodeReader.IN_USE, failure())
        assertEquals("never connected", 0, Node.connections)
    }

    @Test fun saysWhenItCantConnect() {
        Node.connectStatus = 133
        assertTrue(failure()!!.startsWith("Couldn't connect"))
        assertEquals("close", Node.ending.last())
    }

    @Test fun saysWhenTheDeviceIsSomethingElse() {
        Node.isMeshtastic = false
        assertTrue(failure()!!.contains("doesn't offer"))
        assertEquals("close", Node.ending.last())
    }

    object Node {
        lateinit var device: BluetoothDevice
        var connections = 0
        var connectStatus = 0
        var isMeshtastic = true
        var written: ByteArray? = null
        var writes = 0
        /** What the nth write is answered with; null drops the link. */
        var beforeWrite: (Int) -> Int? = { 0 }
        val waiting = ArrayDeque<ByteArray>()
        val ending = mutableListOf<String>()
        val service = BluetoothGattService(UUID.fromString(Meshtastic.SERVICE), 0).apply {
            addCharacteristic(BluetoothGattCharacteristic(UUID.fromString(Meshtastic.TO_RADIO), BluetoothGattCharacteristic.PROPERTY_WRITE, 0))
            addCharacteristic(BluetoothGattCharacteristic(UUID.fromString(Meshtastic.FROM_RADIO), BluetoothGattCharacteristic.PROPERTY_READ, 0))
        }

        fun reset() {
            connections = 0; connectStatus = 0; isMeshtastic = true; written = null; writes = 0; beforeWrite = { 0 }
            ending.clear(); waiting.clear()
            waiting += listOf(OWN, OTHER, COMPLETE, MESSAGE).map { it.hexToBytesOrNull()!! }
        }
    }

    @Implements(BluetoothGatt::class)
    class FakeNodeGatt : ShadowBluetoothGatt() {
        @org.robolectric.annotation.RealObject lateinit var gatt: BluetoothGatt

        @Implementation override fun requestMtu(mtu: Int): Boolean = later { gattCallback.onMtuChanged(gatt, mtu, 0) }
        @Implementation override fun discoverServices(): Boolean = later { gattCallback.onServicesDiscovered(gatt, 0) }
        @Implementation override fun getService(uuid: UUID): BluetoothGattService? = Node.service.takeIf { Node.isMeshtastic && it.uuid == uuid }

        @Implementation override fun writeCharacteristic(c: BluetoothGattCharacteristic, value: ByteArray, type: Int): Int {
            val status = Node.beforeWrite(++Node.writes)
            if (status == 0) Node.written = value
            later {
                if (status == null) gattCallback.onConnectionStateChange(gatt, 19, BluetoothProfile.STATE_DISCONNECTED)
                else gattCallback.onCharacteristicWrite(gatt, c, status)
            }
            return 0
        }

        @Implementation fun readCharacteristic(c: BluetoothGattCharacteristic): Boolean = later {
            gattCallback.onCharacteristicRead(gatt, c, Node.waiting.removeFirstOrNull() ?: ByteArray(0), 0)
        }

        @Implementation override fun disconnect() {
            Node.ending += "disconnect"
            later { gattCallback.onConnectionStateChange(gatt, 0, BluetoothProfile.STATE_DISCONNECTED) }
        }

        @Implementation override fun close() { Node.ending += "close" }
    }

    private companion object {
        fun later(answer: () -> Unit): Boolean { thread { Thread.sleep(5); answer() }; return true }
        val BluetoothGatt.shadow get() = org.robolectric.shadow.api.Shadow.extract<FakeNodeGatt>(this)
        const val OWN =
            "080922870108D487CB8D0A124D0A09216131623263336434120C426173652053746174696F6E1A04424153452206313233343536282B38" +
                "0242206B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B6B1A120D60D3CA1A15401182C818FA012501000000" +
                "2D804D2B6B32150857159A9981401D00004841250000A03F28C09A0C5001"
        const val OTHER =
            "080922310842121F0A09213030303030303432120B48696C6C746F7020E29BB01A03E29BB02809250000E8C02D70262B6B38014802"
        const val COMPLETE =
            "38AD9E04"
        const val MESSAGE =
            "0803121A0D4200000015D4C3B2A122090801120568656C6C6F3505000000"
    }
}
