package com.opendroid.ai.core.llm

/**
 * Fixed routing rules for every request. This is the single list to edit;
 * changes need the owner's approval and a PR. Nothing here is user-configurable.
 */
object OpenRouterPolicy {
    const val MODEL = "deepseek/deepseek-v4-flash-0731"

    data class AllowedProvider(
        val slug: String,         // sent in provider.order / provider.only
        val displayName: String,  // what OpenRouter reports back as "provider"
        val region: String, // as listed by OpenRouter; not confirmed per request
        val isFallback: Boolean
    )

    val PROVIDERS: List<AllowedProvider> = listOf(
        AllowedProvider("inceptron/fp4", "Inceptron", "listed as EU", isFallback = false),
        AllowedProvider("baseten/fp8", "Baseten", "listed as US", isFallback = true)
    )

    fun isModelAllowed(model: String): Boolean = model == MODEL

    /** The `provider` object attached to every request. */
    fun providerObject(): Map<String, Any> {
        val slugs = PROVIDERS.map { it.slug }
        return mapOf(
            "order" to slugs,
            "only" to slugs,
            "allow_fallbacks" to false,
            "zdr" to true,
            "data_collection" to "deny"
        )
    }

    /** Matches the provider named in a reply against the list. Null means not allowed. */
    fun match(reportedProvider: String?): AllowedProvider? {
        val reported = reportedProvider?.trim()?.lowercase().orEmpty()
        if (reported.isEmpty()) return null
        return PROVIDERS.firstOrNull {
            reported == it.displayName.lowercase() ||
                reported == it.slug.lowercase() ||
                reported == it.slug.substringBefore('/').lowercase()
        }
    }

    class DisallowedProviderException(reported: String?) : Exception(
        "Stopped: the reply came from a provider that is not on the approved list (${reported ?: "unknown"}). " +
            "The answer was discarded and no action was taken."
    )

    /** What the user sees after each reply. */
    fun describe(p: AllowedProvider): String {
        val base = "${p.displayName} (${p.region}) · $MODEL"
        return if (p.isFallback) "Notice: backup provider used (${p.region}). $base" else base
    }
}
