/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.domain

/**
 * Which audio devices to try connecting, in order. [order] is the user's priority list,
 * [paired] the addresses still paired with the phone, [connected] those whose audio is up now.
 */
object AutoConnectPlan {
    fun candidates(order: List<String>, paired: Set<String>, connected: Set<String>, preferHigher: Boolean): List<String> {
        val usable = order.filter { it in paired }
        val firstConnected = usable.indexOfFirst { it in connected }
        return when {
            firstConnected == 0 -> emptyList() // the favourite is already connected
            firstConnected > 0 && !preferHigher -> emptyList() // something on the list is connected; leave it
            firstConnected > 0 -> usable.take(firstConnected) // only devices above the connected one
            else -> usable
        }
    }
}
