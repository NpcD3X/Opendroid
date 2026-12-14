package com.opendroid.ai.core.llm

import com.opendroid.ai.core.llm.prompts.AgentPrompts
import com.opendroid.ai.core.llm.prompts.UntrustedText
import com.opendroid.ai.data.models.ChatMessage

/**
 * The planner call: the fixed planner prompt plus the user's own message. Nothing else is
 * added (a retry adds one fixed sentence from the app, see PlanRouting): no memory, no profile, no device state, no earlier replies.
 */
internal fun buildPlanningRequest(userMsg: ChatMessage, retryHint: String? = null): LLMRequest = LLMRequest(
    systemPrompt = AgentPrompts.PLANNER_SYSTEM_PROMPT,
    // A retry adds one fixed instruction from the app, as a second user turn. No model output is echoed back.
    messages = listOf(userMsg.copy(imageBase64 = null, contactPickerData = null)) +
        listOfNotNull(retryHint?.let { ChatMessage(id = userMsg.id + "-retry", text = it, sender = ChatMessage.Sender.USER) }),
    temperature = 0.1f,
    maxTokens = 1500,
    responseFormat = ResponseFormat.JSON
)

/** A words-only reply: the fixed chat prompt plus [buildHistoryForModel]. */
internal fun buildChatRequest(history: List<ChatMessage>): LLMRequest = LLMRequest(
    systemPrompt = AgentPrompts.CHAT_SYSTEM_PROMPT,
    messages = buildHistoryForModel(history),
    temperature = 0.5f,
    maxTokens = 500,
    responseFormat = ResponseFormat.TEXT
)

/**
 * What the model may see of an earlier conversation. The user's own messages go through as
 * typed. Every reply from the app is fenced as untrusted, because a reply can contain text
 * read from a web page, and never carries an image.
 */
internal fun buildHistoryForModel(messages: List<ChatMessage>, maxMessages: Int = 10): List<ChatMessage> =
    messages.takeLast(maxMessages).map { message ->
        when (message.sender) {
            ChatMessage.Sender.USER -> message.copy(imageBase64 = null, contactPickerData = null)
            ChatMessage.Sender.AGENT -> message.copy(
                text = UntrustedText.fence("earlier reply", message.text),
                imageBase64 = null,
                contactPickerData = null
            )
        }
    }
