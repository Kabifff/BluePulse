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

import android.content.Context
import com.stpaulmesh.bluepulse.domain.AutoConnectPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Connects your audio devices in your order of preference: asks Android to connect the first,
 * waits a few seconds, then tries the next, for a few rounds. Started from the Tools screen, the
 * Quick Settings tile, or when Bluetooth turns on.
 */
object AutoConnector {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val _status = MutableStateFlow<String?>(null)
    /** What the last run did, for the screen and the tile. */
    val status: StateFlow<String?> = _status
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    @Synchronized
    fun run(context: Context, settings: SettingsStore) {
        if (job?.isActive == true) return
        _running.value = true
        job = scope.launch {
            val manager = PairedDeviceManager(context.applicationContext)
            try {
                _status.value = connect(manager, settings)
            } finally {
                manager.close()
                finished(coroutineContext.job)
            }
        }
    }

    /** A cancelled run ends a little later, and by then a new one may have started. */
    @Synchronized
    private fun finished(run: Job) {
        if (run === job) _running.value = false
    }

    @Synchronized
    fun cancel() {
        job?.cancel()
        job = null
        _running.value = false
        _status.value = "Stopped."
    }

    private suspend fun connect(manager: PairedDeviceManager, settings: SettingsStore): String {
        if (ScanManager.bluetoothAdapter?.isEnabled != true) return "Bluetooth is off."
        manager.open()
        delay(PROXY_WAIT_MS) // Android hands over the audio profiles asynchronously
        manager.refresh()
        fun names() = manager.devices.value.associate { it.address to it.name }
        fun audioUp() = manager.devices.value.filter { it.profiles.isNotEmpty() }.map { it.address }.toSet()
        val order = settings.autoConnectOrder.value
        if (order.isEmpty()) return "Choose your devices first."
        val paired = manager.devices.value.map { it.address }.toSet()
        val plan = AutoConnectPlan.candidates(order, paired, audioUp(), settings.autoConnectPreferHigher.value)
        if (plan.isEmpty()) {
            val up = order.firstOrNull { it in audioUp() }
            return up?.let { "${names()[it] ?: it} is already connected." } ?: "None of your devices are paired any more."
        }
        val waitMs = settings.autoConnectWaitSec.value.coerceIn(3, 60) * 1_000L
        repeat(settings.autoConnectRounds.value.coerceIn(1, 5)) { round ->
            for (address in plan) {
                val name = names()[address] ?: address
                _status.value = "Trying $name…" + if (round > 0) " (round ${round + 1})" else ""
                if (!manager.setAudioConnected(address, true)) {
                    return "This phone doesn't let apps connect audio directly. Use Bluetooth settings."
                }
                val until = System.currentTimeMillis() + waitMs
                while (System.currentTimeMillis() < until) {
                    delay(POLL_MS)
                    manager.refresh()
                    if (address in audioUp()) return "Connected to $name."
                }
            }
        }
        return "None of your devices answered. Are they on and nearby?"
    }

    private const val PROXY_WAIT_MS = 1_500L
    private const val POLL_MS = 1_000L
}
