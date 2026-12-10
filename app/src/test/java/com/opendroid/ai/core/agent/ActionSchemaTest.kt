package com.opendroid.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [ActionSchema] — the typed action registry used to validate
 * LLM-produced params, inject defaults, and feed the planning prompt.
 *
 * Pure logic, no Android dependencies.
 */
class ActionSchemaTest {

    // ── validateParams ──────────────────────────────────────────────────

    @Test
    fun `valid when required param is present`() {
        val (result, enriched) = ActionSchema.validateParams("OPEN_APP", mapOf("appName" to "Camera"))
        assertTrue(result is ActionSchema.ValidationResult.Valid)
        assertEquals("Camera", enriched["appName"])
    }

    @Test
    fun `a placeholder or unresolved step reference counts as a missing message`() {
        listOf(
            "...", "…", "null", "", "   ", "<message>", "[s1.result]", "<result of s1>",
            "Weather: {{s1.result}}", "{{s1}}", "\${s1}", "\$\$s2","Forecast: \$s2"
        ).forEach { message ->
            val (result, enriched) = ActionSchema.validateParams(
                "TYPE_TEXT", mapOf("searchText" to "Search", "content" to message)
            )
            assertEquals(message, ActionSchema.ValidationResult.MissingParams(listOf("content")), result)
            assertFalse(message, enriched.containsKey("content"))
        }
    }

    @Test
    fun `a placeholder search text or content is missing on every typing action`() {
        val cases = listOf(
            Triple("TYPE_TEXT", mapOf("searchText" to "<field>", "content" to "hi"), "searchText"),
            Triple("TYPE_TEXT", mapOf("searchText" to "Search", "content" to "..."), "content")
        )
        cases.forEach { (action, params, missing) ->
            val (result, _) = ActionSchema.validateParams(action, params)
            assertEquals(action, ActionSchema.ValidationResult.MissingParams(listOf(missing)), result)
        }
    }

    @Test
    fun `real message text is still valid, dollar amounts and brackets inside included`() {
        listOf("Weather: Sunny", "I owe you \$5", "Running late [again]", "a < b").forEach { message ->
            val (result, enriched) = ActionSchema.validateParams(
                "TYPE_TEXT", mapOf("searchText" to "Search", "content" to message)
            )
            assertTrue(message, result is ActionSchema.ValidationResult.Valid)
            assertEquals(message, enriched["content"])
        }
    }

    @Test
    fun `missing required param is reported`() {
        val (result, _) = ActionSchema.validateParams("OPEN_APP", emptyMap())
        assertTrue(result is ActionSchema.ValidationResult.MissingParams)
        assertTrue((result as ActionSchema.ValidationResult.MissingParams).params.contains("appName"))
    }

    @Test
    fun `unknown action yields InvalidAction`() {
        val (result, _) = ActionSchema.validateParams("NONEXISTENT_ACTION", emptyMap())
        assertTrue(result is ActionSchema.ValidationResult.InvalidAction)
    }

    // ── applyDefaults ───────────────────────────────────────────────────

    @Test
    fun `applyDefaults leaves provided params untouched`() {
        val enriched = ActionSchema.applyDefaults("OPEN_APP", mapOf("appName" to "Spotify"))
        assertEquals("Spotify", enriched["appName"])
    }

    // ── Lookup utilities ────────────────────────────────────────────────

    @Test
    fun `getAction finds known actions and misses unknown ones`() {
        assertNotNull(ActionSchema.getAction("OPEN_APP"))
        assertNull(ActionSchema.getAction("NOPE"))
    }

    @Test
    fun `isValid reflects schema membership`() {
        assertTrue(ActionSchema.isValid("CHAT"))
        assertFalse(ActionSchema.isValid("NOPE"))
    }

    @Test
    fun `getAllActionNames is non-empty and sorted`() {
        val names = ActionSchema.getAllActionNames()
        assertTrue(names.isNotEmpty())
        assertTrue(names.contains("OPEN_APP"))
        assertEquals(names.sorted(), names)
    }

    @Test
    fun `getSimpleActions separates simple from compound actions`() {
        val simple = ActionSchema.getSimpleActions()
        assertTrue(simple.contains("WAIT")) // isSimple = true
    }
}
