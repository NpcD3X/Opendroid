package com.opendroid.ai.core.llm

import com.opendroid.ai.data.models.LLMConfig
import com.opendroid.ai.data.models.selectedModelFor
import com.opendroid.ai.data.models.withActiveProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderCatalogTest {

    @Test
    fun `OpenRouter is the only provider and its model is the policy model`() {
        assertEquals(listOf("OpenRouter"), ProviderCatalog.providers)
        assertEquals(OpenRouterPolicy.MODEL, ProviderCatalog.defaultModel("OpenRouter"))
        assertTrue(ProviderCatalog.requiresApiKey("OpenRouter"))
        assertFalse(ProviderCatalog.isOnDevice("OpenRouter"))
    }

    @Test
    fun `names of removed providers are unknown and are not mapped to anything`() {
        listOf("OpenAI", "Anthropic Claude", "Google Gemini", "Groq", "Ollama", "On-Device AI", "Gemma 4 (On-device)")
            .forEach { name ->
                assertFalse(name, ProviderCatalog.isKnown(name))
                assertEquals(name, ProviderCatalog.canonicalName(name))
                assertThrows(IllegalArgumentException::class.java) { ProviderCatalog.defaultModel(name) }
                assertThrows(IllegalArgumentException::class.java) { LLMConfig().withActiveProvider(name) }
            }
    }

    @Test
    fun `canonicalName only trims`() {
        assertEquals("OpenRouter", ProviderCatalog.canonicalName("  OpenRouter "))
        assertEquals("openrouter", ProviderCatalog.canonicalName("openrouter"))
        assertFalse(ProviderCatalog.isKnown("openrouter"))
    }

    @Test
    fun `a saved model other than the policy model is still reported as saved but never forced`() {
        val config = LLMConfig(
            activeProvider = "OpenRouter",
            activeModel = "some/other-model",
            selectedModels = null
        )
        // The factory forces OpenRouterPolicy.MODEL on every request; this only checks the lookup.
        assertEquals("some/other-model", config.selectedModelFor("OpenRouter"))
        assertEquals(OpenRouterPolicy.MODEL, LLMConfig(selectedModels = emptyMap()).selectedModelFor("OpenRouter"))
    }
}
