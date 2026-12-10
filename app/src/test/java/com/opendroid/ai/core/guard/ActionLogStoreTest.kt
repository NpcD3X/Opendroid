package com.opendroid.ai.core.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActionLogStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val day = 24L * 60 * 60 * 1000
    private val t0 = 1_700_000_000_000L

    @Test fun `entries are appended and listed newest first`() {
        var now = t0
        val s = ActionLogStore(tmp.newFolder(), { now })
        s.append("OPEN_APP", "org.mozilla.firefox", "ok")
        now += 1000
        s.append("CLICK_TEXT", "org.mozilla.firefox", "failed")
        val all = s.readAll()
        assertEquals(listOf("CLICK_TEXT", "OPEN_APP"), all.map { it.action })
    }

    @Test fun `old lines are never rewritten - a new entry only adds a line`() {
        val dir = tmp.newFolder()
        val s = ActionLogStore(dir, { t0 })
        s.append("WAIT", null, "ok")
        val before = dir.listFiles()!!.single().readText()
        s.append("WAIT", null, "ok")
        assertTrue(dir.listFiles()!!.single().readText().startsWith(before))
    }

    @Test fun `files older than 30 days are deleted and newer ones kept`() {
        var now = t0
        val s = ActionLogStore(tmp.newFolder(), { now })
        s.append("OLD", null, "ok")
        now += 31 * day
        s.append("NEW", null, "ok")
        assertEquals(1, s.cleanup())
        assertEquals(listOf("NEW"), s.readAll().map { it.action })
    }

    @Test fun `29 day old entries survive cleanup`() {
        var now = t0
        val s = ActionLogStore(tmp.newFolder(), { now })
        s.append("KEEP", null, "ok")
        now += 29 * day
        assertEquals(0, s.cleanup())
        assertEquals(1, s.readAll().size)
    }

    @Test fun `tabs and newlines in values cannot forge a log line`() {
        val s = ActionLogStore(tmp.newFolder(), { t0 })
        s.append("WAIT", "pkg\nFAKE\tLINE", "ok", "a\nb")
        assertEquals(1, s.readAll().size)
    }
}
