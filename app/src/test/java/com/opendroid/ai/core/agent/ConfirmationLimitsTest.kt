package com.opendroid.ai.core.agent

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmationLimitsTest {

    // ---- values over 500 characters are refused, not shown cut off ----

    @Test fun `a long TYPE_TEXT is refused with a plain message`() {
        val message = tooLongToShow(mapOf("content" to "a".repeat(501)))

        assertEquals(
            "The value of \"content\" is too long for me to show you in full, so I won't do it.",
            message
        )
    }

    @Test fun `a long AGENT_FOLDER_CREATE content is refused even when the file name is fine`() {
        val message = tooLongToShow(mapOf("filename" to "notes.txt", "content" to "line ".repeat(13_000)))

        assertNotNull(message)
        assertTrue(message!!.contains("\"content\""))
        assertTrue(message.contains("too long for me to show you in full, so I won't do it"))
    }

    @Test fun `exactly 500 characters is still allowed to be shown`() {
        assertNull(tooLongToShow(mapOf("content" to "a".repeat(500))))
        assertNull(tooLongToShow(emptyMap()))
    }

    @Test fun `one long value among short ones is enough to refuse`() {
        assertNotNull(tooLongToShow(mapOf("a" to "x", "b" to "y".repeat(501), "c" to "z")))
    }

    @Test fun `a plan with one long value is refused as a whole before the card`() {
        val steps = listOf(
            step("s1", "OPEN_APP", mapOf("appName" to "Firefox")),
            step("s2", "TYPE_TEXT", mapOf("searchText" to "Search", "content" to "a".repeat(501)))
        )
        assertEquals(
            "The value of \"content\" is too long for me to show you in full, so I won't do it.",
            planTooLongToShow(steps)
        )
        assertNull(planTooLongToShow(steps.take(1)))
    }

    @Test fun `the refusal comes before the plan is stored or shown`() {
        val dir = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
        val loop = File(dir, "src/main/java/com/opendroid/ai/core/agent/AgentLoop.kt").readText()
        val refuseAt = loop.indexOf("planTooLongToShow(plan.steps)")
        val storeAt = loop.indexOf("planManager.startNewPlan(plan, context, PlanStatus.PROPOSED)")
        assertTrue(refuseAt in 0 until storeAt)
    }

    private fun step(id: String, action: String, params: Map<String, String>) =
        com.opendroid.ai.data.models.PlanStep(stepId = id, order = 1, description = "d", action = action, params = params)

    // ---- bidi and zero-width characters are shown as markers ----

    @Test fun `bidi controls become visible markers`() {
        assertEquals("a[U+202E]b[U+202C]c", visibleText("a\u202Eb\u202Cc"))
        assertEquals("[U+2066]x[U+2069]", visibleText("\u2066x\u2069"))
        assertEquals("[U+200E][U+200F][U+061C]", visibleText("\u200E\u200F\u061C"))
    }

    @Test fun `zero-width characters become visible markers`() {
        assertEquals("pay[U+200B]ment", visibleText("pay\u200Bment"))
        assertEquals("[U+200C][U+200D][U+2060][U+FEFF]", visibleText("\u200C\u200D\u2060\uFEFF"))
        assertEquals("[U+00AD]", visibleText("\u00AD"))
    }

    @Test fun `ordinary text and other unicode pass through unchanged`() {
        val text = "Hello, world! caf\u00E9 \u4F60\u597D \uD83D\uDE00 \u2026"
        assertEquals(text, visibleText(text))
    }
}
