package com.stpaulmesh.bluepulse.data

import java.io.File

/** Called only on the history store's single writer thread. */
internal class HistoryFile(private val file: File) {
    fun save(json: String) {
        val tmp = File(file.path + ".tmp")
        try {
            tmp.outputStream().use {
                it.write(json.toByteArray())
                it.fd.sync()
            }
            check(tmp.renameTo(file)) { "Could not replace ${file.name}" }
        } finally {
            tmp.delete()
        }
    }

    fun clear() {
        for (path in listOf(File(file.path + ".tmp"), file)) {
            check(!path.exists() || path.delete()) { "Could not remove ${path.name}" }
        }
    }
}
