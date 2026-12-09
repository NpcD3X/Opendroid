package com.opendroid.ai.core.llm

import com.opendroid.ai.core.llm.error.LLMError
import com.opendroid.ai.data.models.LLMConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionTestPlannerTest {

    @Test
    fun `connection test persists the on-screen key before probing`() {
        // The provider under test reads the saved config; the key field saves on a 1 s
        // debounce, so the saved config can still hold the previous key.
        val saved = LLMConfig(apiKeys = mapOf("OpenRouter" to "old-key"))
        val onScreen = saved.copy(apiKeys = mapOf("OpenRouter" to "new-key"))

        val flushed = ConnectionTestPlanner.withCandidateConnection(
            saved = saved,
            candidate = onScreen,
            providerName = "OpenRouter"
        )

        assertEquals("new-key", flushed.apiKeys["OpenRouter"])
    }

    @Test
    fun `missing api key is AuthMissing without probing`() {
        val gap = ConnectionTestPlanner.configurationGap(
            LLMConfig(apiKeys = emptyMap()),
            "OpenRouter"
        )
        assertEquals(LLMError.AuthMissing, gap?.reason)
        assertEquals("OpenRouter", gap?.provider)
    }

    @Test
    fun `a blank key counts as missing and a real key as configured`() {
        assertEquals(
            LLMError.AuthMissing,
            ConnectionTestPlanner.configurationGap(LLMConfig(apiKeys = mapOf("OpenRouter" to "  ")), "OpenRouter")?.reason
        )
        val config = LLMConfig(apiKeys = mapOf("OpenRouter" to "sk-test"))
        assertEquals(listOf("OpenRouter"), ConnectionTestPlanner.configuredProviders(config))
        assertNull(ConnectionTestPlanner.configurationGap(config, "OpenRouter"))
    }

    @Test
    fun `the only provider to test is OpenRouter`() {
        assertEquals(listOf("OpenRouter"), ConnectionTestPlanner.cloudProviders())
        assertTrue(ConnectionTestPlanner.configuredProviders(LLMConfig()).isEmpty())
    }

    @Test
    fun `success never encodes failure as latency`() {
        val connected = ConnectionTestPlanner.success(
            provider = "OpenRouter",
            model = "some/model",
            latencyMs = 342L,
            testedAtMillis = 1L
        )
        assertEquals(342L, connected.latencyMs)
        assertEquals("some/model", connected.model)
    }
}
