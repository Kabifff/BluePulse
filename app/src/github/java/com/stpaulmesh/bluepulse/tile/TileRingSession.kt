/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * The order of steps follows node-tile by Lesley De Keyser
 * (https://github.com/lesleyxyz/node-tile), MIT License, Copyright (c) 2024 Lesley De Keyser.
 * Its full license text is in THIRD_PARTY_NOTICES.md at the top of this project.
 */
package com.stpaulmesh.bluepulse.tile

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * One connection to a Tile, to ring it:
 * 1. Connect, find Tile's service (0xFEED) and its command and response characteristics.
 * 2. Before the channel opens: ask which Tile this is (Tile Data Information), then send a random
 *    challenge (AUTHENTICATE) and OPEN_CHANNEL.
 * 3. Derive the channel key from the saved Tile key, and send READY, which the Tile answers with
 *    its features. A wrong key shows up here: the Tile closes the channel.
 * 4. Finish the start-up steps the Tile app does (diagnostics, connection settings, time),
 *    answering the Tile's keep-alive checks on the way.
 * 5. Play the find tune, stay connected while it plays, then disconnect.
 */
@SuppressLint("MissingPermission")
internal class TileRingSession(
    private val context: Context,
    private val adapter: BluetoothAdapter,
    private val address: String,
    private val keyFor: (String) -> AccountTile?
) : BluetoothGattCallback() {

    sealed class Result {
        data class Ringing(val tileName: String) : Result()
        data class Failed(val message: String) : Result()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val toa = TileToa()
    private var gatt: BluetoothGatt? = null
    private var command: BluetoothGattCharacteristic? = null
    private val connected = CompletableDeferred<Boolean>()
    private val discovered = CompletableDeferred<Boolean>()
    private var opDone: CompletableDeferred<Boolean>? = null
    private val writeLock = Mutex()
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
    private val waiters = ConcurrentHashMap<Int, CompletableDeferred<TileToa.Response>>()
    private val diagDone = CompletableDeferred<Unit>()
    /** Completes when the channel closes or the link drops; [closeReason] says why. */
    private val closed = CompletableDeferred<Unit>()
    @Volatile private var closeReason: Int? = null

    suspend fun ring(): Result = try {
        run()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // An answer cut short, or Bluetooth permission taken away halfway: say so instead of crashing.
        Log.w("TileRingSession", "Ringing failed", e)
        Result.Failed("The Tile's answer didn't make sense. Try again closer to it.")
    } finally {
        if (!keepOpen) disconnect()
    }

    /** Set once the tune is playing: the connection stays up until it ends. */
    @Volatile private var keepOpen = false

    private suspend fun run(): Result {
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return Result.Failed("This Tile isn't available.")
        gatt = runCatching { device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE) }.getOrNull()
            ?: return Result.Failed("Couldn't connect to the Tile.")
        if (withTimeoutOrNull(15_000) { connected.await() } != true) {
            return Result.Failed("Couldn't connect to the Tile. Bring the phone closer and try again.")
        }
        gatt?.discoverServices()
        if (withTimeoutOrNull(10_000) { discovered.await() } != true) return Result.Failed("Couldn't read the Tile's services.")
        val service = gatt?.getService(FEED_SERVICE)
        command = service?.getCharacteristic(MEP_COMMAND)
        val response = service?.getCharacteristic(MEP_RESPONSE)
        if (command == null || response == null) return Result.Failed("This Tile doesn't offer the ring service Blue Pulse uses.")
        if (!enableNotify(response)) return Result.Failed("The Tile didn't let Blue Pulse listen for its answers.")
        scope.launch { for (raw in incoming) handle(raw) }

        // Which Tile is this?
        val available = request(toa.connectionless(TileToa.CMD_TDI, byteArrayOf(TileToa.TDI_AVAILABLE.toByte())), TileToa.RSP_TDI)
            ?: return Result.Failed("The Tile didn't answer. Try again closer to it.")
        if (available.clean.firstOrNull()?.toInt() == TileToa.ERROR || available.clean.size < 2) {
            return Result.Failed("The Tile didn't say which Tile it is.")
        }
        if ((available.clean[1].toInt() shr TileToa.TDI_BIT_TILE_ID) and 1 != 1) return Result.Failed("The Tile didn't say which Tile it is.")
        val idAnswer = request(toa.connectionless(TileToa.CMD_TDI, byteArrayOf(TileToa.TDI_TILE_ID.toByte())), TileToa.RSP_TDI)
            ?: return Result.Failed("The Tile didn't answer. Try again closer to it.")
        if (idAnswer.clean.size < 2) return Result.Failed("The Tile didn't say which Tile it is.")
        val tileId = TileToa.hex(idAnswer.clean.copyOfRange(1, idAnswer.clean.size))
        val tile = keyFor(tileId)
            ?: return Result.Failed("This Tile isn't in your Tile account, so Blue Pulse has no key for it.")

        // Owner check and channel
        toa.newChallenge()
        request(toa.connectionless(TileToa.CMD_AUTHENTICATE, toa.randA), TileToa.RSP_AUTHENTICATE)
            ?: return Result.Failed("The Tile didn't answer the sign-in. Try again closer to it.")
        val open = request(toa.connectionless(TileToa.CMD_OPEN_CHANNEL, toa.randA), TileToa.RSP_OPEN_CHANNEL)
            ?: return Result.Failed("The Tile didn't open a channel. Try again closer to it.")
        toa.openChannel(open.data, tile.authKey)
        val ready = requestInChannel(TileToa.CMD_READY, byteArrayOf(19), TileToa.RSP_READY)
            ?: return Result.Failed(closedMessage())
        toa.onReady(ready.clean)

        // The start-up steps the Tile app does before anything else.
        if (toa.supports(TileToa.Feature.TFC)) send(TileToa.CMD_TFC, byteArrayOf(1, 1))
        else if (toa.supports(TileToa.Feature.TDG)) send(TileToa.CMD_TDG, byteArrayOf(1))
        if (withTimeoutOrNull(6_000) { diagDone.await() } != null) {
            if (toa.supports(TileToa.Feature.PPM)) send(TileToa.CMD_PPM, byteArrayOf(2))
            if (toa.supports(TileToa.Feature.ADV_INT)) requestInChannel(TileToa.CMD_ADV_INT, byteArrayOf(2), TileToa.RSP_ADV_INT, 3_000)
            if (toa.supports(TileToa.Feature.TCU)) requestInChannel(TileToa.CMD_TCU, byteArrayOf(3) + TileToa.TCU_LOW_DUTY, TileToa.RSP_TCU, 3_000)
            if (toa.supports(TileToa.Feature.TIME)) send(TileToa.CMD_TIME, TileToa.timePayload(System.currentTimeMillis()))
        }
        if (closed.isCompleted) return Result.Failed(closedMessage())

        // Ring
        val play = byteArrayOf(TileToa.SONG_PLAY.toByte()) + TileToa.VOLUME_HIGH +
            if (toa.supports(TileToa.Feature.TSD)) byteArrayOf(RING_SECONDS.toByte()) else ByteArray(0)
        val song = requestInChannel(TileToa.CMD_SONG, play, TileToa.RSP_SONG, 6_000)
            ?: return Result.Failed(if (closed.isCompleted) closedMessage() else "The Tile didn't start ringing. Try again.")
        if (song.clean.firstOrNull()?.toInt() != TileToa.SONG_PLAY_OK) return Result.Failed("The Tile refused to ring.")

        // Keep the connection (and its keep-alive answers) up while the tune plays.
        keepOpen = true
        scope.launch {
            withTimeoutOrNull(RING_SECONDS * 1_000L + 2_000) { closed.await() }
            disconnect()
        }
        return Result.Ringing(tile.name)
    }

    private fun closedMessage(): String = when (closeReason) {
        TileToa.CLOSE_MIC_FAILURE -> "The Tile refused the saved key. Sign in to Tile again in Settings to refresh it."
        null -> "The Tile didn't accept the connection. Try again."
        LINK_LOST -> "The connection to the Tile dropped. Try again closer to it."
        else -> "The Tile closed the connection. Try again."
    }

    // ---------------------------------------------------------------- answers

    private suspend fun handle(raw: ByteArray) {
        val r = toa.parse(raw) ?: return
        waiters.remove(r.prefix)?.let {
            it.complete(r)
            return
        }
        when (r.prefix) {
            TileToa.RSP_TKA -> if (r.clean.firstOrNull()?.toInt() == TileToa.TKA_CHECK) send(TileToa.CMD_TKA, byteArrayOf(3))
            TileToa.RSP_TDG -> when (r.clean.firstOrNull()?.toInt()) {
                TileToa.TDG_DATA_END, TileToa.TDG_ERROR -> diagDone.complete(Unit)
            }
            TileToa.RSP_CLOSE_CHANNEL -> {
                if (closeReason == null) closeReason = r.data.firstOrNull()?.toInt() ?: 0
                closed.complete(Unit)
            }
        }
    }

    /** Sends a connectionless [packet] and waits for the answer with [answerPrefix]. */
    private suspend fun request(packet: ByteArray, answerPrefix: Int, timeoutMs: Long = 6_000): TileToa.Response? {
        val d = CompletableDeferred<TileToa.Response>()
        waiters[answerPrefix] = d
        if (!write(packet)) {
            waiters.remove(answerPrefix)
            return null
        }
        return await(d, answerPrefix, timeoutMs)
    }

    private suspend fun requestInChannel(prefix: Int, data: ByteArray, answerPrefix: Int, timeoutMs: Long = 6_000): TileToa.Response? {
        val d = CompletableDeferred<TileToa.Response>()
        waiters[answerPrefix] = d
        if (!send(prefix, data)) {
            waiters.remove(answerPrefix)
            return null
        }
        return await(d, answerPrefix, timeoutMs)
    }

    private suspend fun await(d: CompletableDeferred<TileToa.Response>, prefix: Int, timeoutMs: Long): TileToa.Response? {
        val r = withTimeoutOrNull(timeoutMs) {
            select<TileToa.Response?> {
                d.onAwait { it }
                closed.onAwait { null }
            }
        }
        waiters.remove(prefix, d)
        return r
    }

    /** Builds and writes one in-channel packet; the counter only moves on as packets go out, in order. */
    private suspend fun send(prefix: Int, data: ByteArray): Boolean = writeLock.withLock {
        writeLocked(toa.inChannel(prefix, data))
    }

    private suspend fun write(packet: ByteArray): Boolean = writeLock.withLock { writeLocked(packet) }

    private suspend fun writeLocked(packet: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = command ?: return false
        val done = CompletableDeferred<Boolean>()
        opDone = done
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, packet, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                @Suppress("DEPRECATION")
                c.value = packet
                @Suppress("DEPRECATION")
                g.writeCharacteristic(c)
            }
        }.getOrDefault(false)
        val ok = started && withTimeoutOrNull(3_000) { done.await() } == true
        opDone = null
        return ok
    }

    private suspend fun enableNotify(c: BluetoothGattCharacteristic): Boolean = writeLock.withLock {
        val g = gatt ?: return@withLock false
        if (!g.setCharacteristicNotification(c, true)) return@withLock false
        val d = c.getDescriptor(CCCD) ?: return@withLock false
        val done = CompletableDeferred<Boolean>()
        opDone = done
        val value = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(d, value) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                d.value = value
                @Suppress("DEPRECATION")
                g.writeDescriptor(d)
            }
        }.getOrDefault(false)
        val ok = started && withTimeoutOrNull(5_000) { done.await() } == true
        opDone = null
        ok
    }

    // ---------------------------------------------------------------- GATT callbacks

    override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
        when (newState) {
            BluetoothProfile.STATE_CONNECTED -> connected.complete(true)
            BluetoothProfile.STATE_DISCONNECTED -> {
                connected.complete(false)
                discovered.complete(false)
                opDone?.complete(false)
                if (closeReason == null) closeReason = LINK_LOST
                closed.complete(Unit)
            }
        }
    }

    override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
        discovered.complete(status == BluetoothGatt.GATT_SUCCESS)
    }

    override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
        opDone?.complete(status == BluetoothGatt.GATT_SUCCESS)
    }

    override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
        opDone?.complete(status == BluetoothGatt.GATT_SUCCESS)
    }

    override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
        if (c.uuid == MEP_RESPONSE) incoming.trySend(value.copyOf())
    }

    @Deprecated("Used before Android 13")
    override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        @Suppress("DEPRECATION")
        if (c.uuid == MEP_RESPONSE) c.value?.let { incoming.trySend(it.copyOf()) }
    }

    @Synchronized
    private fun disconnect() {
        incoming.close()
        gatt?.let { g ->
            runCatching { g.disconnect() }
            runCatching { g.close() }
        }
        gatt = null
    }

    companion object {
        const val RING_SECONDS = TILE_RING_SECONDS
        private const val LINK_LOST = -1
        val FEED_SERVICE: UUID = UUID.fromString("0000feed-0000-1000-8000-00805f9b34fb")
        val MEP_COMMAND: UUID = UUID.fromString("9d410018-35d6-f4dd-ba60-e7bd8dc491c0")
        val MEP_RESPONSE: UUID = UUID.fromString("9d410019-35d6-f4dd-ba60-e7bd8dc491c0")
        private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
