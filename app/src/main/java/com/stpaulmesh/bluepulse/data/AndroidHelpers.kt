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
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.IntentCompat

/** The device a Bluetooth broadcast is about. */
fun Intent.bluetoothDevice(): BluetoothDevice? =
    IntentCompat.getParcelableExtra(this, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)

/** The battery level (0-100) a connected device last reported, or null. Android has it, but hides the method from apps. */
fun BluetoothDevice.batteryPercent(): Int? =
    runCatching { javaClass.getMethod("getBatteryLevel").invoke(this) as? Int }.getOrNull()?.takeIf { it in 0..100 }

/** Presses and releases a media key (one of KeyEvent's KEYCODE_MEDIA_ codes) for whichever app is playing. */
fun AudioManager.pressMediaKey(keyCode: Int) {
    val now = SystemClock.uptimeMillis()
    dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
    dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
}
