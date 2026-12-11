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

import android.content.Context
import com.stpaulmesh.bluepulse.decoder.GattValueDecoder
import org.json.JSONObject

/** Human-readable names for company IDs, services, characteristics and descriptors. */
object AssignedNumbers {
    private var companies: Map<String, String> = emptyMap()
    private var services: Map<String, String> = emptyMap()
    private var characteristics: Map<String, String> = emptyMap()
    private var descriptors: Map<String, String> = emptyMap()

    fun load(context: Context) {
        runCatching {
            val text = context.assets.open("bluetooth_names.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            companies = root.getJSONObject("companies").toMap()
            services = root.getJSONObject("services").toMap()
            characteristics = root.getJSONObject("characteristics").toMap()
            descriptors = root.getJSONObject("descriptors").toMap()
        }
    }

    private fun JSONObject.toMap(): Map<String, String> =
        keys().asSequence().associate { it.uppercase() to getString(it) }

    fun company(id: Int?): String? = id?.let { companies["%04X".format(it)] }
    fun service(uuid: String): String? = services[GattValueDecoder.shortId(uuid)]
    fun characteristic(uuid: String): String? = characteristics[GattValueDecoder.shortId(uuid)]
    fun descriptor(uuid: String): String? = descriptors[GattValueDecoder.shortId(uuid)]

    /** "Battery (180F)" or the full UUID when unknown. */
    fun label(name: String?, uuid: String): String {
        val id = GattValueDecoder.shortId(uuid)
        return if (name != null) "$name ($id)" else uuid.uppercase()
    }
}
