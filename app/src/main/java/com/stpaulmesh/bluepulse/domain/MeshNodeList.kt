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

import com.stpaulmesh.bluepulse.decoder.MeshFrame
import com.stpaulmesh.bluepulse.decoder.MeshNode
import com.stpaulmesh.bluepulse.decoder.Meshtastic
import kotlinx.coroutines.delay

/** The nodes one Meshtastic radio knows about, itself first in [own]. */
data class MeshNodeList(val own: MeshNode?, val others: List<MeshNode>, val readMs: Long) {
    fun heardSince(ms: Long): Int = others.count { it.lastHeardMs != null && it.lastHeardMs >= ms }
}

/** Why the list couldn't be read. [message] is for the user. */
class MeshException(override val message: String) : Exception(message)

enum class MeshSort(val label: String) { HEARD("Last heard"), HOPS("Fewest hops"), NAME("Name") }

fun List<MeshNode>.sortedFor(sort: MeshSort): List<MeshNode> = when (sort) {
    MeshSort.HEARD -> sortedByDescending { it.lastHeardMs ?: 0 }
    MeshSort.HOPS -> sortedWith(
        compareBy<MeshNode> { it.viaInternet }.thenBy { it.hopsAway ?: Int.MAX_VALUE }.thenByDescending { it.lastHeardMs ?: 0 }
    )
    MeshSort.NAME -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
}

/** The two things a connection to a node has to do. */
interface MeshLink {
    suspend fun write(bytes: ByteArray)
    /** The next thing the node has for its phone; empty when there's nothing. */
    suspend fun read(): ByteArray
}

object MeshNodeReader {
    const val IN_USE = "Another app is using this node right now. Disconnect it there, for example in the Meshtastic app, then try again."
    private const val NO_ANSWER = "The node didn't answer. Move closer and try again."
    private const val MAX_READS = 5_000
    private const val MAX_EMPTY = 50
    private const val EMPTY_PAUSE_MS = 100L

    /**
     * Asks for the node list and reads up to its end, never past it. What follows are messages waiting for the
     * user's Meshtastic app, and a node hands each one over only once: reading them here would lose them.
     */
    suspend fun read(link: MeshLink, nowMs: () -> Long = System::currentTimeMillis, onCount: (Int) -> Unit = {}): MeshNodeList {
        val nodes = LinkedHashMap<Long, MeshNode>()
        var own: Long? = null
        var empty = 0
        link.write(Meshtastic.requestNodes())
        repeat(MAX_READS) {
            val bytes = link.read()
            if (bytes.isEmpty()) {
                if (++empty >= MAX_EMPTY) throw MeshException(NO_ANSWER)
                delay(EMPTY_PAUSE_MS)
                return@repeat
            }
            empty = 0
            when (val frame = Meshtastic.parse(bytes)) {
                is MeshFrame.MyNumber -> own = frame.num
                is MeshFrame.Node -> {
                    val n = frame.node
                    if (own == null) own = n.num // a node always starts with itself
                    nodes[n.num] = nodes[n.num]?.updatedBy(n) ?: n
                    onCount(nodes.size)
                }
                is MeshFrame.Complete -> {
                    if (frame.nonce != Meshtastic.ONLY_NODES) throw MeshException(IN_USE)
                    return MeshNodeList(nodes[own], nodes.values.filter { it.num != own }, nowMs())
                }
                // Messages before the end of our list: some other app's request is mixed up with ours. Stop at once.
                MeshFrame.Traffic -> throw MeshException(IN_USE)
                MeshFrame.Other, null -> Unit
            }
        }
        throw MeshException(NO_ANSWER)
    }
}
