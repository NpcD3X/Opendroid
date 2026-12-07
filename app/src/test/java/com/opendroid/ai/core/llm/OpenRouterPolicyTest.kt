package com.opendroid.ai.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRouterPolicyTest {
    @Test fun `model and provider list are fixed`() {
        assertEquals("deepseek/deepseek-v4-flash-0731", OpenRouterPolicy.MODEL)
        assertEquals(listOf("inceptron/fp4", "baseten/fp8"), OpenRouterPolicy.PROVIDERS.map { it.slug })
        assertFalse(OpenRouterPolicy.isModelAllowed("google/gemini-2.0-flash-exp:free"))
    }

    @Test fun `request pins providers, zdr and no data collection, with no fallbacks`() {
        val p = OpenRouterPolicy.providerObject()
        assertEquals(listOf("inceptron/fp4", "baseten/fp8"), p["order"])
        assertEquals(listOf("inceptron/fp4", "baseten/fp8"), p["only"])
        assertEquals(false, p["allow_fallbacks"])
        assertEquals(true, p["zdr"])
        assertEquals("deny", p["data_collection"])
    }

    @Test fun `replies from other providers are rejected`() {
        assertNotNull(OpenRouterPolicy.match("Inceptron"))
        assertNotNull(OpenRouterPolicy.match("baseten"))
        assertNull(OpenRouterPolicy.match("DeepSeek"))
        assertNull(OpenRouterPolicy.match("Together"))
        assertNull(OpenRouterPolicy.match(""))
        assertNull(OpenRouterPolicy.match(null))
    }

    @Test fun `US backup shows a visible notice`() {
        assertTrue(OpenRouterPolicy.describe(OpenRouterPolicy.match("Baseten")!!).startsWith("Notice"))
        assertFalse(OpenRouterPolicy.describe(OpenRouterPolicy.match("Inceptron")!!).startsWith("Notice"))
    }

    @Test fun `audit line has no content fields`() {
        val line = RequestAuditLog.format("t", OpenRouterPolicy.MODEL, "Inceptron", "listed as EU", 120, "ok")
        assertTrue(line.contains("\"bytes\":120"))
        assertFalse(line.contains("content"))
        assertFalse(line.contains("messages"))
    }
}
