package com.opendroid.ai.core.agent

import com.opendroid.ai.data.models.Plan

/**
 * How a typed task becomes a plan. Everything typed in the task box is a task. The planner
 * uses CHAT only for pure conversation, and two things are retried exactly once each:
 * a reply that is not a plan (asked again for only the JSON), and a CHAT-only plan for a message
 * that asks for something on the phone (asked again with a stronger instruction). A second
 * failure is shown as a fixed sentence; the model's own text is never shown.
 */
internal object PlanRouting {

    const val FAILURE_MESSAGE = "I couldn't make a plan from that. Your text is kept; try again."

    /** Added to the user turn (never the system prompt) on the retry for a reply that was not a plan. */
    const val JSON_ONLY_HINT = "Reply with only the JSON object for the plan. No other words, no code fences."

    /** Added to the user turn on the retry for a CHAT-only reply to a request for something on the phone. */
    const val ROUTING_HINT =
        "This is a task for the phone, not a chat. You CAN open Firefox, search, type, click, scroll, read the page " +
            "and work with files in the agent's folder, using the listed actions. Make a plan with those actions. " +
            "Do not use CHAT, and never say that you cannot open apps or browse."

    private val DEVICE_REQUEST = Regex(
        """\b(open|launch|search|look\s?up|google|find|type|enter|click|tap|press|scroll|read|save|write|create|browse|visit|go\s+to|check|download)\b""",
        RegexOption.IGNORE_CASE
    )

    /** True when the message asks for something to be done on the device. */
    fun asksForDeviceAction(text: String): Boolean = DEVICE_REQUEST.containsMatchIn(text)

    /** A plan whose every step only talks. */
    fun isChatOnly(plan: Plan): Boolean =
        plan.steps.isNotEmpty() && plan.steps.all { it.action.trim().equals("CHAT", ignoreCase = true) }

    sealed class Outcome {
        data class Planned(val plan: Plan) : Outcome()
        object Unparseable : Outcome()
    }

    /**
     * [ask] sends one planning request, with an optional extra instruction for the user turn, and
     * returns the model's raw reply. [parse] turns a reply into a plan or throws.
     */
    suspend fun obtain(
        userText: String,
        ask: suspend (hint: String?) -> String,
        parse: (String) -> Plan
    ): Outcome {
        var plan = tryParse(ask(null), parse)
        if (plan == null) plan = tryParse(ask(JSON_ONLY_HINT), parse)
        if (plan == null) return Outcome.Unparseable
        if (isChatOnly(plan) && asksForDeviceAction(userText)) {
            // One retry. If it is still CHAT (or is not a plan) the first answer is shown as it is.
            val second = tryParse(ask(ROUTING_HINT), parse)
            if (second != null && !isChatOnly(second)) plan = second
        }
        return Outcome.Planned(plan)
    }

    private fun tryParse(raw: String, parse: (String) -> Plan): Plan? =
        try {
            parse(raw).takeIf { it.steps.isNotEmpty() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
}
