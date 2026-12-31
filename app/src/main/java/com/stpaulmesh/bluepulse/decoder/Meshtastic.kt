/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.decoder

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/** One radio on a Meshtastic mesh, as the connected node knows it. Null is "it didn't say". */
data class MeshNode(
    val num: Long,
    val longName: String? = null,
    val shortName: String? = null,
    val hardware: String? = null,
    val role: String? = null,
    /** 0 to 100; [poweredExternally] when the node reports it's plugged in. */
    val batteryPercent: Int? = null,
    val poweredExternally: Boolean = false,
    val voltage: Float? = null,
    /** How much of the time the LoRa channel is in use, in percent. */
    val channelUse: Float? = null,
    /** How much of the last hour this node spent transmitting, in percent. */
    val airTime: Float? = null,
    val uptimeSeconds: Long? = null,
    val snr: Float? = null,
    val lastHeardMs: Long? = null,
    /** 0 is heard directly. */
    val hopsAway: Int? = null,
    /** Reached over the internet (MQTT), not by radio. */
    val viaInternet: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null
) {
    /** The way Meshtastic writes a node's number. */
    val id: String get() = String.format(Locale.ROOT, "!%08x", num)
    val displayName: String get() = longName ?: "Meshtastic ${id.takeLast(4)}"
    val badge: String get() = shortName ?: id.takeLast(4)

    /** The same node, told about again: what's new wins, what's missing stays. */
    fun updatedBy(o: MeshNode) = MeshNode(
        num, o.longName ?: longName, o.shortName ?: shortName, o.hardware ?: hardware, o.role ?: role,
        o.batteryPercent ?: batteryPercent, o.poweredExternally || poweredExternally, o.voltage ?: voltage,
        o.channelUse ?: channelUse, o.airTime ?: airTime, o.uptimeSeconds ?: uptimeSeconds, o.snr ?: snr,
        o.lastHeardMs ?: lastHeardMs, o.hopsAway ?: hopsAway, o.viaInternet || viaInternet,
        o.latitude ?: latitude, o.longitude ?: longitude
    )
}

/** What a node sends its phone app, as far as Blue Pulse needs it. */
sealed interface MeshFrame {
    data class Node(val node: MeshNode) : MeshFrame
    data class MyNumber(val num: Long) : MeshFrame
    data class Complete(val nonce: Long) : MeshFrame
    /** Something from the mesh, such as a message. Its content isn't read. */
    data object Traffic : MeshFrame
    data object Other : MeshFrame
}

/**
 * The part of Meshtastic's Bluetooth protocol that lists nodes. Field numbers are from
 * github.com/meshtastic/protobufs (mesh.proto, telemetry.proto, config.proto).
 */
object Meshtastic {
    const val SERVICE = "6BA1B218-15A8-461F-9FA8-5DCAE273EAFD"
    const val TO_RADIO = "F75C76D2-129E-4DAD-A1DD-7866124401E7"
    const val FROM_RADIO = "2C55E69E-4993-11ED-B878-0242AC120002"

    /** The request number that means "only the node list". Older firmware sends its settings too. */
    const val ONLY_NODES = 69421L

    fun isMeshtastic(packet: ParsedAdPacket): Boolean = packet.serviceUuids.any { it.equals(SERVICE, ignoreCase = true) }

    /** ToRadio { want_config_id } */
    fun requestNodes(nonce: Long = ONLY_NODES): ByteArray {
        val out = mutableListOf((3 shl 3).toByte())
        var v = nonce
        while (v >= 0x80) {
            out += (v and 0x7F or 0x80).toByte()
            v = v ushr 7
        }
        out += v.toByte()
        return out.toByteArray()
    }

    /** Null for bytes that aren't a whole FromRadio message. */
    fun parse(bytes: ByteArray): MeshFrame? = try {
        var frame: MeshFrame = MeshFrame.Other
        ProtoReader(bytes).forEach { field, v ->
            when (field) {
                2 -> frame = MeshFrame.Traffic
                3 -> frame = MeshFrame.MyNumber(myNumber(v.bytes()))
                4 -> node(v.bytes())?.let { frame = MeshFrame.Node(it) }
                7 -> frame = MeshFrame.Complete(v.uint32())
            }
        }
        frame
    } catch (_: MalformedProto) {
        null
    }

    private fun myNumber(bytes: ByteArray): Long {
        var num = 0L
        ProtoReader(bytes).forEach { field, v -> if (field == 1) num = v.uint32() }
        return num
    }

    private fun node(bytes: ByteArray): MeshNode? {
        var n = MeshNode(0)
        ProtoReader(bytes).forEach { field, v ->
            when (field) {
                1 -> n = n.copy(num = v.uint32())
                2 -> n = user(n, v.bytes())
                3 -> n = position(n, v.bytes())
                4 -> n = n.copy(snr = v.float().takeIf { it.isFinite() })
                5 -> n = n.copy(lastHeardMs = (v.uint32() * 1000).takeIf { it > 0 })
                6 -> n = metrics(n, v.bytes())
                8 -> n = n.copy(viaInternet = v.uint32() != 0L)
                9 -> n = n.copy(hopsAway = v.uint32().takeIf { it <= 7 }?.toInt())
            }
        }
        return n.takeIf { it.num != 0L }
    }

    private fun user(node: MeshNode, bytes: ByteArray): MeshNode {
        // Client is the usual role, and fields at zero aren't sent.
        var n = node.copy(role = ROLES[0])
        ProtoReader(bytes).forEach { field, v ->
            when (field) {
                2 -> n = n.copy(longName = text(v.bytes(), 40))
                3 -> n = n.copy(shortName = text(v.bytes(), 8))
                5 -> n = n.copy(hardware = hardware(v.uint32()))
                7 -> n = n.copy(role = ROLES.getOrNull(v.uint32().coerceAtMost(1000).toInt()))
            }
        }
        return n
    }

    private fun position(node: MeshNode, bytes: ByteArray): MeshNode {
        var lat: Double? = null
        var lon: Double? = null
        ProtoReader(bytes).forEach { field, v ->
            when (field) {
                1 -> lat = v.uint32().toInt() / 1e7
                2 -> lon = v.uint32().toInt() / 1e7
            }
        }
        val a = lat ?: return node
        val o = lon ?: return node
        return if (a !in -90.0..90.0 || o !in -180.0..180.0 || (a == 0.0 && o == 0.0)) node else node.copy(latitude = a, longitude = o)
    }

    private fun metrics(node: MeshNode, bytes: ByteArray): MeshNode {
        var n = node
        fun percent(v: ProtoReader.Value) = v.float().takeIf { it in 0f..100f }
        ProtoReader(bytes).forEach { field, v ->
            when (field) {
                1 -> v.uint32().let { b ->
                    // Over 100 means plugged in. 0 is what boards without a battery gauge send.
                    n = if (b > 100) n.copy(batteryPercent = null, poweredExternally = true)
                    else n.copy(batteryPercent = b.toInt().takeIf { it > 0 }, poweredExternally = false)
                }
                2 -> n = n.copy(voltage = v.float().takeIf { it > 0f && it < 100f })
                3 -> n = n.copy(channelUse = percent(v))
                4 -> n = n.copy(airTime = percent(v))
                5 -> n = n.copy(uptimeSeconds = v.uint32())
            }
        }
        return n
    }

    /** Names come from strangers' radios: one line, no control characters, not endless. */
    private fun text(bytes: ByteArray, max: Int): String? =
        String(bytes, Charsets.UTF_8).filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() && it != '\u200D' }
            .trim().take(max).ifEmpty { null }

    private val ROLES = listOf(
        "Client", "Muted client", "Router", "Router and client", "Repeater", "Tracker", "Sensor", "TAK", "Hidden client",
        "Lost and found", "TAK tracker", "Late router", "Base client"
    )

    private fun hardware(model: Long): String? = when (model) {
        254L -> "Virtual node"
        255L -> "Custom hardware"
        else -> HARDWARE.getOrNull(model.coerceAtMost(1000).toInt())?.takeIf { it != "-" }?.replace('_', ' ')
    }

    private val HARDWARE = (
        "- TLORA_V2 TLORA_V1 TLORA_V2_1_1P6 TBEAM HELTEC_V2_0 TBEAM_V0P7 T_ECHO TLORA_V1_1P3 RAK4631 HELTEC_V2_1 " +
        "HELTEC_V1 LILYGO_TBEAM_S3_CORE RAK11200 NANO_G1 TLORA_V2_1_1P8 TLORA_T3_S3 NANO_G1_EXPLORER NANO_G2_ULTRA " +
        "LORA_TYPE WIPHONE WIO_WM1110 RAK2560 HELTEC_HRU_3601 HELTEC_WIRELESS_BRIDGE STATION_G1 RAK11310 " +
        "MAKERFABS_TRACKER MAKERFABS_RESERVED CANARYONE RP2040_LORA STATION_G2 LORA_RELAY_V1 T_ECHO_PLUS PPR " +
        "GENIEBLOCKS NRF52_UNKNOWN PORTDUINO ANDROID_SIM DIY_V1 NRF52840_PCA10059 DR_DEV M5STACK HELTEC_V3 " +
        "HELTEC_WSL_V3 BETAFPV_2400_TX BETAFPV_900_NANO_TX RPI_PICO HELTEC_WIRELESS_TRACKER HELTEC_WIRELESS_PAPER " +
        "T_DECK T_WATCH_S3 PICOMPUTER_S3 HELTEC_HT62 EBYTE_ESP32_S3 ESP32_S3_PICO CHATTER_2 HELTEC_WIRELESS_PAPER_V1_0 " +
        "HELTEC_WIRELESS_TRACKER_V1_0 UNPHONE TD_LORAC CDEBYTE_EORA_S3 TWC_MESH_V4 NRF52_PROMICRO_DIY " +
        "RADIOMASTER_900_BANDIT_NANO HELTEC_CAPSULE_SENSOR_V3 HELTEC_VISION_MASTER_T190 HELTEC_VISION_MASTER_E213 " +
        "HELTEC_VISION_MASTER_E290 HELTEC_MESH_NODE_T114 SENSECAP_INDICATOR TRACKER_T1000_E RAK3172 WIO_E5 " +
        "RADIOMASTER_900_BANDIT ME25LS01_4Y10TD RP2040_FEATHER_RFM95 M5STACK_COREBASIC M5STACK_CORE2 RPI_PICO2 " +
        "M5STACK_CORES3 SEEED_XIAO_S3 MS24SF1 TLORA_C6 WISMESH_TAP ROUTASTIC MESH_TAB MESHLINK XIAO_NRF52_KIT " +
        "THINKNODE_M1 THINKNODE_M2 T_ETH_ELITE HELTEC_SENSOR_HUB MUZI_BASE HELTEC_MESH_POCKET SEEED_SOLAR_NODE " +
        "NOMADSTAR_METEOR_PRO CROWPANEL LINK_32 SEEED_WIO_TRACKER_L1 SEEED_WIO_TRACKER_L1_EINK MUZI_R1_NEO T_DECK_PRO " +
        "T_LORA_PAGER M5STACK_RESERVED WISMESH_TAG RAK3312 THINKNODE_M5 HELTEC_MESH_SOLAR T_ECHO_LITE HELTEC_V4 " +
        "M5STACK_C6L M5STACK_CARDPUTER_ADV HELTEC_WIRELESS_TRACKER_V2 T_WATCH_ULTRA THINKNODE_M3 WISMESH_TAP_V2 RAK3401 " +
        "RAK6421 THINKNODE_M4 THINKNODE_M6 MESHSTICK_1262 TBEAM_1_WATT T5_S3_EPAPER_PRO TBEAM_BPF MINI_EPAPER_S3 " +
        "TDISPLAY_S3_PRO HELTEC_MESH_NODE_T096 MESH_TRACKER_X1 THINKNODE_M7 THINKNODE_M8 THINKNODE_M9 HELTEC_V4_R8 " +
        "HELTEC_MESH_NODE_T1 STATION_G3 T_IMPULSE_PLUS T_ECHO_CARD SEEED_WIO_TRACKER_L2 CROWPANEL_P4 " +
        "HELTEC_MESH_TOWER_V2 MESHNOLOGY_W10 HELTEC_RC32 HELTEC_RC52 HELTEC_RCC6 SEEED_WIO_TRACKER_L1_PRO_1W " +
        "MESHNOLOGY_W12 MESHPAGER_X2 T_CONNECT_PRO AXIOMETA_GENESIS_MINI MAKERFABS_NOMAD_TERMINAL THINKNODE_MX NODARA " +
        "HELTEC_MESH_POCKET_V2 MESHNOLOGY_W15 M5STACK_SOLAR_NODE RAK11722 "
        ).trim().split(' ')
}

internal class MalformedProto : Exception()

/** Reads protobuf fields from bytes that may be cut off or nonsense: it throws [MalformedProto], and nothing else. */
internal class ProtoReader(private val data: ByteArray) {
    private var at = 0

    /** A field's value, checked for the type it's asked for. */
    class Value(private val number: Long?, private val data: ByteArray?, private val fixed32: Boolean) {
        fun bytes(): ByteArray = data ?: throw MalformedProto()
        fun uint32(): Long = (number ?: throw MalformedProto()) and 0xFFFFFFFFL
        fun float(): Float = if (fixed32) Float.fromBits(uint32().toInt()) else throw MalformedProto()
    }

    fun forEach(use: (field: Int, value: Value) -> Unit) {
        while (at < data.size) {
            val tag = varint()
            val field = (tag ushr 3).toInt()
            val value = when ((tag and 7).toInt()) {
                0 -> Value(varint(), null, false)
                1 -> { take(8); Value(null, null, false) }
                2 -> varint().let { n -> if (n !in 0..data.size) throw MalformedProto() else Value(null, take(n.toInt()), false) }
                5 -> Value(ByteBuffer.wrap(take(4)).order(ByteOrder.LITTLE_ENDIAN).int.toLong(), null, true)
                else -> throw MalformedProto()
            }
            use(field, value)
        }
    }

    private fun take(n: Int): ByteArray {
        if (n > data.size - at) throw MalformedProto()
        return data.copyOfRange(at, at + n).also { at += n }
    }

    private fun varint(): Long {
        var out = 0L
        for (shift in 0 until 70 step 7) {
            if (at >= data.size) throw MalformedProto()
            val b = data[at++].toInt()
            out = out or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return out
        }
        throw MalformedProto()
    }
}
