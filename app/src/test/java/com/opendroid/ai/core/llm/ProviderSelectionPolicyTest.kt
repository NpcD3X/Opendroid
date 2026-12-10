package com.opendroid.ai.core.llm

import com.opendroid.ai.core.agent.ActionRisk
import com.opendroid.ai.core.llm.error.LLMError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderSelectionPolicyTest {
    @Test
    fun `fallback provider cannot answer with high impact actions`() {
        assertFalse(ProviderSelectionPolicy.acceptsOutput(isFallback = true, listOf("ASK_USER", "CLICK_TEXT")))
        assertFalse(ProviderSelectionPolicy.acceptsOutput(isFallback = true, listOf("DELETE_FILE")))
        assertFalse(ProviderSelectionPolicy.acceptsOutput(isFallback = true, listOf("NOT_A_REAL_ACTION")))
    }

    @Test
    fun `fallback provider may answer with low impact actions or none`() {
        assertTrue(ProviderSelectionPolicy.acceptsOutput(isFallback = true, listOf("ASK_USER")))
        assertTrue(ProviderSelectionPolicy.acceptsOutput(isFallback = true, emptyList()))
    }

    @Test
    fun `active provider output is not limited by fallback risk`() {
        assertTrue(ProviderSelectionPolicy.acceptsOutput(isFallback = false, listOf("CLICK_TEXT")))
    }

    @Test
    fun `with one provider there is never a fallback candidate`() {
        assertEquals(
            emptyList<String>(),
            ProviderSelectionPolicy.explicitFallbacks(
                activeProvider = "OpenRouter",
                configuredFallbacks = listOf("OpenRouter", "OpenAI", "unknown", "Ollama"),
                risk = ActionRisk.READ_ONLY
            )
        )
    }

    @Test
    fun `high impact plans do not cross provider boundaries automatically`() {
        assertEquals(
            emptyList<String>(),
            ProviderSelectionPolicy.explicitFallbacks(
                activeProvider = "OpenRouter",
                configuredFallbacks = listOf("OpenRouter"),
                risk = ActionRisk.IRREVERSIBLE
            )
        )
    }

    @Test
    fun `only malformed output can escalate`() {
        assertTrue(ProviderSelectionPolicy.shouldEscalateMalformed(LLMError.MalformedResponse, true))
        assertFalse(ProviderSelectionPolicy.shouldEscalateMalformed(LLMError.Network, true))
        assertEquals(
            LLMError.MalformedResponse,
            ProviderSelectionPolicy.terminalError("OpenRouter", 1)
        )
    }
}
