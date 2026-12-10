package com.opendroid.ai.core.llm

import com.opendroid.ai.data.models.ChatMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

interface LLMProvider {
    val name: String
    val availableModels: List<String>
    suspend fun complete(request: LLMRequest): LLMResponse
    fun streamComplete(request: LLMRequest): Flow<String>
    suspend fun isAvailable(): Boolean
}

/**
 * Ephemeral provider configuration captured with a resolved request. It is
 * deliberately excluded from serialization and renders only as redacted text.
 */
class ProviderRequestConfig(
    val apiKey: String,
    val endpoint: String
) {
    override fun toString(): String = "<redacted provider configuration>"
}

@Serializable
data class LLMRequest(
    val systemPrompt: String,
    val messages: List<ChatMessage>,
    /**
     * Resolved by [WrappedLLMProvider] from the provider/model pairing. Direct
     * provider callers may leave it null and receive the catalog default.
     */
    val model: String? = null,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 2000,
    val responseFormat: ResponseFormat = ResponseFormat.JSON,
    val retryPolicy: RetryPolicy = RetryPolicy.DEFAULT,
    @Transient
    val providerConfig: ProviderRequestConfig? = null
)

enum class ResponseFormat {
    JSON, TEXT
}

enum class RetryPolicy {
    DEFAULT,
    NONE
}

@Serializable
data class LLMResponse(
    val content: String,
    val tokensUsed: Int,
    val model: String,
    val provider: String,
    val latencyMs: Long
)

fun List<ChatMessage>.toOpenAIMessages(systemPrompt: String): List<Map<String, Any>> {
    val messagesList = mutableListOf<Map<String, Any>>()
    messagesList.add(mapOf("role" to "system", "content" to systemPrompt))
    this.forEach { msg ->
        val role = if (msg.sender == ChatMessage.Sender.USER) "user" else "assistant"
        // Images are never sent: the message text is all that leaves the phone.
        messagesList.add(mapOf("role" to role, "content" to msg.text))
    }
    return messagesList
}
