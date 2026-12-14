package com.opendroid.ai.core.agent

import com.opendroid.ai.data.models.Plan
import com.opendroid.ai.data.models.PlanStep

/**
 * What the approval card and the spoken approval prompt tell the user before a plan runs.
 * Built from the steps themselves, never from the model's own summary of its plan. Every
 * step is listed in full: its action and every parameter with its exact value (the typed text,
 * the search query, the file name, the file content). Nothing is shortened: a value over
 * [CONFIRM_VALUE_CAP] characters never reaches the card because the plan is refused when it is
 * built (see [tooLongToShow]). Hidden bidirectional and zero-width characters appear as
 * visible markers such as [U+202E]; line breaks appear as a visible symbol.
 */
object PlanApprovalSummary {

    /** One entry per step, in order: the action and all of its values. The card numbers them. */
    fun stepLines(plan: Plan): List<String> =
        plan.steps.sortedBy { it.order }.map { describe(it) }

    fun stepCount(plan: Plan): String = if (plan.steps.size == 1) "1 step" else "${plan.steps.size} steps"

    fun spokenPrompt(plan: Plan): String =
        "I've planned ${stepCount(plan)}. Read them on the card and approve with your fingerprint, or cancel."

    private fun describe(step: PlanStep): String {
        val action = actionLabel(step.action)
        val values = step.params.entries.joinToString(", ") { (k, v) -> "${shown(k)}: \"${shown(v)}\"" }
        return if (values.isEmpty()) action else "$action ($values)"
    }

    private fun shown(raw: String): String =
        visibleText(raw).replace("\r\n", "\u23CE").replace('\n', '\u23CE').replace('\r', '\u23CE')

    private fun actionLabel(action: String): String =
        visibleText(action.trim()).ifBlank { "Unknown action" }
}
