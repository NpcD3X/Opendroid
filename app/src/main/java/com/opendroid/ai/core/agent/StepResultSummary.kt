package com.opendroid.ai.core.agent

import com.opendroid.ai.core.memory.ExecutionHistoryPrivacy
import com.opendroid.ai.data.models.PlanStep
import com.opendroid.ai.data.models.StepStatus

/**
 * What the closing chat message repeats from a finished plan. Only steps that really READ
 * something (page text from the screen, text from a file) count, and only those carry the
 * "Page text" or "File text" badge. The other steps' result lines ("Firefox is open!", a
 * typed-text confirmation) are ours, never page text, and never badged as such.
 */
internal object StepResultSummary {

    /** Actions whose result is text taken from the screen of another app. */
    val PAGE_ACTIONS: Set<String> = setOf(ExecutionHistoryPrivacy.PAGE_TEXT_ACTION)

    enum class Kind { PAGE, FILE }

    data class Reads(val text: String, val kind: Kind)

    fun reads(steps: List<PlanStep>): Reads? {
        val parts = mutableListOf<String>()
        var kind = Kind.PAGE
        for (step in steps) {
            if (step.status != StepStatus.COMPLETED) continue
            val result = step.result?.takeIf { it.length > 5 && !it.startsWith("{") } ?: continue
            val action = step.action.trim().uppercase()
            when {
                action == ExecutionHistoryPrivacy.FILE_TEXT_ACTION -> {
                    kind = Kind.FILE
                    parts += result
                }
                action in PAGE_ACTIONS -> parts += result
            }
        }
        return if (parts.isEmpty()) null else Reads(parts.joinToString(". "), kind)
    }
}
