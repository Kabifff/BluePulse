package com.stpaulmesh.bluepulse.data

import java.io.File
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class HistoryFileTest {
    @get:Rule val tmp = TemporaryFolder()
    @Test fun clearRemovesBothCopiesBeforeLaterSaves() {
        val file = File(tmp.root, "history")
        val store = HistoryFile(file)
        store.save("[1]")
        val partial = File(tmp.root, "history.tmp").apply { writeText("partial") }
        store.clear()
        check(!file.exists() && !partial.exists())
        store.clear()
        store.save("[2]")
        check(file.readText() == "[2]")
    }

    @Test fun failedClearIsReportedAndCanBeRetried() {
        val file = File(tmp.root, "history")
        val store = HistoryFile(file)
        store.save("[1]")
        val blocker = File(tmp.newFolder("history.tmp"), "busy").apply { writeText("test") }
        check(runCatching { store.clear() }.isFailure)
        check(file.readText() == "[1]")
        blocker.delete()
        HistoryFile(file).clear()
        check(!file.exists())
    }
}
