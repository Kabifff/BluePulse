/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.hid

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.stpaulmesh.bluepulse.data.ScanManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.Executors

data class HidStatus(
    val supported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
    val registered: Boolean = false,
    val hostName: String? = null,
    val hostAddress: String? = null,
    val message: String? = null
) {
    val connected: Boolean get() = hostAddress != null
}

/**
 * Turns the phone into a Bluetooth keyboard, touchpad and media remote for a computer, tablet
 * or TV, using Android's HID Device profile (Android 9+; a few phones leave it out).
 */
class HidDeviceController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sendLock = Mutex()
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var hid: BluetoothHidDevice? = null
    @Volatile private var host: BluetoothDevice? = null
    /** Between [start] and [stop]. Android hands over the service some time after start asks for it. */
    @Volatile private var wanted = false

    private val _status = MutableStateFlow(HidStatus())
    val status: StateFlow<HidStatus> = _status

    /** The computer's keyboard layout, so typed text comes out right. */
    @Volatile var layout: KeyboardLayout = KeyboardLayout.US

    private var jiggleJob: Job? = null
    private val _jiggling = MutableStateFlow(false)
    /** Mouse jiggle: nudges the pointer now and then so the computer doesn't lock or sleep. */
    val jiggling: StateFlow<Boolean> = _jiggling

    @SuppressLint("MissingPermission")
    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            _status.value = HidStatus(message = "Needs Android 9 or newer.")
            return
        }
        if (hid != null) return
        val adapter = ScanManager.bluetoothAdapter ?: return
        wanted = true
        active = this
        val ok = runCatching {
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    if (!wanted) { // stopped while waiting
                        runCatching { adapter.closeProfileProxy(profile, proxy) }
                        return
                    }
                    hid = proxy as BluetoothHidDevice
                    register(proxy)
                }

                override fun onServiceDisconnected(profile: Int) {
                    hid = null
                    host = null
                    _status.value = HidStatus(message = "Bluetooth keyboard service stopped.")
                }
            }, BluetoothProfile.HID_DEVICE)
        }.getOrDefault(false)
        if (!ok) _status.value = HidStatus(message = "This phone doesn't offer the Bluetooth keyboard (HID device) profile.")
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private fun register(proxy: BluetoothHidDevice) {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Blue Pulse Remote", "Keyboard, touchpad and media keys", "Blue Pulse",
            BluetoothHidDevice.SUBCLASS1_COMBO, HidReports.DESCRIPTOR
        )
        val callback = object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                _status.value = _status.value.copy(
                    registered = registered,
                    message = if (registered) "Ready. Connect from your computer, or pick a paired one below." else "Not registered."
                )
                if (registered && pluggedDevice != null) runCatching { proxy.connect(pluggedDevice) }
            }

            override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
                when (state) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        host = device
                        _status.value = _status.value.copy(
                            hostAddress = device.address,
                            hostName = runCatching { device.name }.getOrNull() ?: device.address,
                            message = null
                        )
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        // Another computer giving up mustn't end the session with the one in use.
                        if (host != null && host?.address != device.address) return
                        host = null
                        _status.value = _status.value.copy(hostAddress = null, hostName = null, message = "Disconnected.")
                    }
                }
            }

            override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
                val size = when (id.toInt()) {
                    HidReports.ID_KEYBOARD -> 8
                    HidReports.ID_MOUSE -> 4
                    else -> 2
                }
                runCatching { proxy.replyReport(device, type, id, ByteArray(size)) }
            }
        }
        val ok = runCatching { proxy.registerApp(sdp, null, null, executor, callback) }.getOrDefault(false)
        if (!ok) _status.value = HidStatus(message = "Android refused to start the Bluetooth keyboard. Another app may be using it.")
    }

    @SuppressLint("MissingPermission")
    fun connectTo(address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val proxy = hid ?: return
        val device = runCatching { ScanManager.bluetoothAdapter?.getRemoteDevice(address) }.getOrNull() ?: return
        val ok = runCatching { proxy.connect(device) }.getOrDefault(false)
        if (!ok) _status.value = _status.value.copy(message = "Couldn't start the connection.")
        else _status.value = _status.value.copy(message = "Connecting…")
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val proxy = hid ?: return
        host?.let { runCatching { proxy.disconnect(it) } }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        wanted = false
        setJiggle(false)
        if (active === this) active = null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val proxy = hid ?: return
        host?.let { runCatching { proxy.disconnect(it) } }
        runCatching { proxy.unregisterApp() }
        runCatching { ScanManager.bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy) }
        hid = null
        host = null
        _status.value = HidStatus()
    }

    @SuppressLint("MissingPermission")
    private fun send(id: Int, data: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val proxy = hid ?: return false
        val device = host ?: return false
        return runCatching { proxy.sendReport(device, id, data) }.getOrDefault(false)
    }

    /** Types [text] on the connected host in its [layout]. Characters with no key are skipped. */
    fun typeText(text: String) {
        val keys = layout
        scope.launch {
            sendLock.withLock {
                text.forEach { ch ->
                    val key = keys.keyFor(ch) ?: return@forEach
                    send(HidReports.ID_KEYBOARD, HidReports.keyboardReport(key.code, key.modifiers))
                    delay(KEY_DELAY_MS)
                    send(HidReports.ID_KEYBOARD, HidReports.KEYBOARD_RELEASE)
                    delay(KEY_DELAY_MS)
                }
            }
        }
    }

    fun pressKey(code: Int, modifiers: Int = 0) {
        scope.launch {
            sendLock.withLock {
                send(HidReports.ID_KEYBOARD, HidReports.keyboardReport(code, modifiers))
                delay(KEY_DELAY_MS)
                send(HidReports.ID_KEYBOARD, HidReports.KEYBOARD_RELEASE)
            }
        }
    }

    fun mediaKey(usage: Int) {
        scope.launch {
            sendLock.withLock {
                send(HidReports.ID_CONSUMER, HidReports.consumerReport(usage))
                delay(KEY_DELAY_MS)
                send(HidReports.ID_CONSUMER, HidReports.consumerReport(0))
            }
        }
    }

    /** Relative pointer movement; called often while the finger moves, so it isn't queued. */
    fun moveMouse(dx: Int, dy: Int, buttons: Int = 0) {
        send(HidReports.ID_MOUSE, HidReports.mouseReport(buttons, dx, dy))
    }

    fun scroll(amount: Int) {
        send(HidReports.ID_MOUSE, HidReports.mouseReport(0, 0, 0, amount))
    }

    fun click(button: Int = 1) {
        scope.launch {
            sendLock.withLock {
                send(HidReports.ID_MOUSE, HidReports.mouseReport(button, 0, 0))
                delay(KEY_DELAY_MS)
                send(HidReports.ID_MOUSE, HidReports.mouseReport(0, 0, 0))
            }
        }
    }

    /**
     * Mouse jiggle: every [everySec] seconds, moves the pointer a few pixels and straight back,
     * which keeps the computer awake without getting in the way.
     */
    fun setJiggle(on: Boolean, everySec: Int = 30) {
        jiggleJob?.cancel()
        jiggleJob = null
        _jiggling.value = on
        if (!on) return
        jiggleJob = scope.launch {
            while (isActive) {
                delay(everySec.coerceIn(5, 600) * 1_000L)
                if (!_status.value.connected) continue
                sendLock.withLock {
                    send(HidReports.ID_MOUSE, HidReports.mouseReport(0, JIGGLE_PX, 0))
                    delay(KEY_DELAY_MS * 4)
                    send(HidReports.ID_MOUSE, HidReports.mouseReport(0, -JIGGLE_PX, 0))
                }
            }
        }
    }

    companion object {
        private const val KEY_DELAY_MS = 12L
        private const val JIGGLE_PX = 4

        /**
         * The remote that's running, if any, so the media widget can send keys through it.
         * It holds only the Application context, and [stop] clears it.
         */
        @SuppressLint("StaticFieldLeak")
        @Volatile var active: HidDeviceController? = null
            private set
    }
}
