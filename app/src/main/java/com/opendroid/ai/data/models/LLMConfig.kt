package com.opendroid.ai.data.models

import kotlinx.serialization.Serializable
import com.opendroid.ai.core.llm.ProviderCatalog

@Serializable
data class LLMConfig(
    val activeProvider: String = "OpenRouter",
    // Read from the catalog rather than repeated here, so one seed cannot drift
    // from the other. It is replaced by the provider's live list on first fetch.
    val activeModel: String = ProviderCatalog.defaultModel("OpenRouter"),
    /**
     * Provider/model pairs. `null` means the setting predates this field and is
     * resolved lazily from [activeProvider]/[activeModel] without an upgrade
     * write. An explicit empty map is a valid migrated value.
     */
    val selectedModels: Map<String, String>? = null,
    val apiKeys: Map<String, String> = emptyMap(), // Provider -> API Key
    val customEndpoints: Map<String, String> = emptyMap(), // Provider -> URL
    val latencyBenchmarks: Map<String, Long> = emptyMap(), // Provider -> latency Ms
    /** Unused: there are no fallback providers. Removed with the settings rebuild. */
    val fallbackProviders: List<String> = emptyList(),
    val elevenLabsApiKey: String = "",
    val elevenLabsVoiceId: String = "",
    val ollamaUrl: String = "",
    // Read via resolvedOllamaTimeoutSeconds(); a cold local model load routinely
    // outlasts the shared client's 15-second limit.
    val ollamaTimeoutSeconds: Int = OllamaTimeout.DEFAULT_SECONDS,
    val copilotUrl: String = "",
    val showFloatingButton: Boolean = true,
    val isDarkMode: Boolean = true,
    val lastModelFetch: Map<String, Long> = emptyMap() // Provider -> last fetch timestamp
)

/** Bounds for the user-set Ollama read/write timeout, in seconds. */
object OllamaTimeout {
    const val DEFAULT_SECONDS = 120
    const val MIN_SECONDS = 15
    const val MAX_SECONDS = 600

    fun clamp(seconds: Int): Int = seconds.coerceIn(MIN_SECONDS, MAX_SECONDS)
}

fun LLMConfig.resolvedOllamaTimeoutSeconds(): Int = OllamaTimeout.clamp(ollamaTimeoutSeconds)

fun LLMConfig.selectedModelFor(providerName: String): String {
    val provider = ProviderCatalog.canonicalName(providerName)
    val migratedPairs = selectedModels
        ?.entries
        ?.associate { (key, value) -> ProviderCatalog.canonicalName(key) to value }
    val legacySelection = activeModel.takeIf {
        ProviderCatalog.canonicalName(activeProvider) == provider && it.isNotBlank()
    }
    val selected = migratedPairs?.get(provider)?.takeIf(String::isNotBlank)
        ?: (if (selectedModels == null) legacySelection else null)
        ?: ProviderCatalog.defaultModel(provider)

    return selected.trim()
}

fun LLMConfig.withSelectedModel(providerName: String, model: String): LLMConfig {
    val provider = ProviderCatalog.canonicalName(providerName)
    require(ProviderCatalog.isKnown(provider)) { "Unknown LLM provider." }
    val safeModel = model.trim().ifBlank { ProviderCatalog.defaultModel(provider) }
    val pairs = buildMap {
        selectedModels?.forEach { (key, value) ->
            put(ProviderCatalog.canonicalName(key), value)
        }
        if (selectedModels == null && activeModel.isNotBlank()) {
            put(ProviderCatalog.canonicalName(activeProvider), activeModel)
        }
        put(provider, safeModel)
    }
    return copy(
        activeModel = if (ProviderCatalog.canonicalName(activeProvider) == provider) safeModel else activeModel,
        selectedModels = pairs
    )
}

fun LLMConfig.withActiveProvider(providerName: String): LLMConfig {
    val provider = ProviderCatalog.canonicalName(providerName)
    require(ProviderCatalog.isKnown(provider)) { "Unknown LLM provider." }
    return copy(
        activeProvider = provider,
        activeModel = selectedModelFor(provider)
    )
}
