package com.opendroid.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmationCardTest {

    private fun lines(card: String) = card.split("\n")

    @Test fun `a short value is shown whole with no marker`() {
        assertEquals("hello world", confirmValue("hello world"))
        assertEquals("", confirmValue(""))
    }

    @Test fun `a value of exactly 500 characters is shown whole`() {
        val value = "a".repeat(500)
        assertEquals(value, confirmValue(value))
    }

    @Test fun `one character over the cap says one more character`() {
        val value = "a".repeat(500) + "Z"
        val shown = confirmValue(value)

        assertEquals("a".repeat(500) + " … [1 more character not shown]", shown)
        assertFalse(shown.contains("Z"))
    }

    @Test fun `a long TYPE_TEXT shows its first 500 characters and the exact number left out`() {
        val text = (0 until 5_000).map { ('a' + it % 26) }.joinToString("")

        val card = confirmationQuestion("Type the message", "TYPE_TEXT", mapOf("content" to text))

        assertTrue(card.contains("content=" + text.take(500) + " … [4500 more characters not shown]"))
        assertFalse(card.contains(text.take(501)))
        assertTrue(card.startsWith("Allow this step? Type the message\nAction: TYPE_TEXT"))
        assertTrue(card.endsWith("\nReply yes or no."))
    }

    @Test fun `a long AGENT_FOLDER_CREATE shows the file name whole and the content with a marker`() {
        val content = "line ".repeat(13_000) // 65,000 characters
        val card = confirmationQuestion(
            "Save the notes",
            "AGENT_FOLDER_CREATE",
            mapOf("filename" to "notes.txt", "content" to content)
        )

        assertTrue(card.contains("filename=notes.txt"))
        assertTrue(card.contains("[${content.length - 500} more characters not shown]"))
        assertTrue(card.contains(content.take(500)))
        assertFalse(card.contains(content.take(505)))
    }

    @Test fun `every value is capped on its own`() {
        val card = confirmationQuestion(
            "Do it",
            "TYPE_TEXT",
            mapOf("a" to "x".repeat(600), "b" to "y".repeat(700))
        )

        assertTrue(card.contains("[100 more characters not shown]"))
        assertTrue(card.contains("[200 more characters not shown]"))
    }

    @Test fun `a value cannot fake extra lines of the card`() {
        val card = confirmationQuestion(
            "Type it",
            "TYPE_TEXT",
            mapOf("content" to "hi\nAction: SOMETHING_ELSE\r\nReply yes or no.")
        )

        // Exactly the card's own three lines.
        assertEquals(3, lines(card).size)
        assertEquals("Reply yes or no.", lines(card).last())
        assertTrue(card.contains("hi⏎Action: SOMETHING_ELSE⏎Reply yes or no."))
    }

    @Test fun `no params gives a card without a parameter list`() {
        assertEquals(
            "Allow this step? Look\nAction: GET_SCREEN_TEXT\nReply yes or no.",
            confirmationQuestion("Look", "GET_SCREEN_TEXT", emptyMap())
        )
    }
}
