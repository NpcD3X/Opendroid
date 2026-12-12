package com.opendroid.ai.core.agent

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun `the confirmation is skipped for a refused step and the refusal is a hard stop`() {
        val dir = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
        val loop = File(dir, "src/main/java/com/opendroid/ai/core/agent/AgentLoop.kt").readText()
        val refuseAt = loop.indexOf("tooLongToShow(params)")
        val askAt = loop.indexOf("confirmationQuestion(step.description, canonical, params)")

        assertTrue(refuseAt in 0 until askAt)
        assertTrue(loop.substring(refuseAt, askAt).contains("ActionResult.Declined(com.opendroid.ai.core.guard.ActionGuard.STOP_PREFIX"))
    }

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

    @Test fun `the card shows a hidden reversal as a marker, not as reversed text`() {
        val card = confirmationQuestion(
            "Type it",
            "TYPE_TEXT",
            mapOf("content" to "send \u202Egpj.exe")
        )

        assertTrue(card.contains("content=send [U+202E]gpj.exe"))
        assertFalse(card.contains('\u202E'))
    }

    @Test fun `markers apply to the description and parameter names too`() {
        val card = confirmationQuestion("Do\u200B it", "TYPE_TEXT", mapOf("na\u202Eme" to "v"))

        assertTrue(card.contains("Do[U+200B] it"))
        assertTrue(card.contains("na[U+202E]me=v"))
        assertFalse(card.any { isInvisibleFormatChar(it) })
    }
}
