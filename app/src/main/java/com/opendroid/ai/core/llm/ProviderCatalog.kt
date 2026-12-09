package com.opendroid.ai.core.llm

/**
 * OpenRouter is the only provider. Display names are persisted, so an old saved name is
 * not silently mapped to anything: [canonicalName] returns it unchanged and the factory
 * then refuses it.
 */
object ProviderCatalog {
    const val OPENROUTER = "OpenRouter"

    val providers: List<String> = listOf(OPENROUTER)

    fun canonicalName(providerName: String): String = providerName.trim()

    fun isKnown(providerName: String): Boolean = canonicalName(providerName) == OPENROUTER

    fun defaultModel(providerName: String): String {
        require(isKnown(providerName)) { "Unknown LLM provider." }
        return OpenRouterPolicy.MODEL
    }

    fun requiresApiKey(providerName: String): Boolean = isKnown(providerName)

    fun isOnDevice(providerName: String): Boolean = false
}
