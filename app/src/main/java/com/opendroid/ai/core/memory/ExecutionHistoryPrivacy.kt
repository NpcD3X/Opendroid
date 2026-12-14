package com.opendroid.ai.core.memory

import com.opendroid.ai.core.agent.ActionSchema
import com.opendroid.ai.core.crash.CrashLogRedactor

/**
 * Redaction rules for the local execution-history sink and macro recorder.
 * Parameters are sorted here as well, so history-derived macro JSON is
 * deterministic across runs.
 */
object ExecutionHistoryPrivacy {
    const val REDACTED = "[REDACTED]"
    const val SENSITIVE_ACTION_DESCRIPTION = "Sensitive action"
    const val PLAN_GENERATION = "PLAN_GENERATION"
    const val FILE_TEXT_ACTION = "AGENT_FOLDER_READ"
    const val FILE_TEXT_PREFIX = "File text: "
    const val PAGE_TEXT_ACTION = "GET_SCREEN_TEXT"

    /** Every action whose result is text read from a page. */
    val PAGE_TEXT_ACTIONS: Set<String> = setOf(PAGE_TEXT_ACTION, "SEARCH")

    fun isPageTextAction(actionName: String): Boolean = PAGE_TEXT_ACTIONS.any { it.equals(actionName.trim(), ignoreCase = true) }
    const val PAGE_TEXT_PREFIX = "Page text: "

    private val sensitiveKey = Regex(
        "(?:api[_-]?key|access[_-]?token|auth[_-]?token|token|secret|password|credential|authorization|bearer|private[_-]?key|client[_-]?secret)",
        RegexOption.IGNORE_CASE
    )

    fun sanitizeParams(
        actionName: String,
        params: Map<String, String>
    ): Map<String, String> = params.toSortedMap().mapValues { (key, value) ->
        val declaredSecret = ActionSchema.getAction(actionName)?.sensitiveParams?.contains(key) == true
        if (actionName.equals("SEND_EMAIL", ignoreCase = true) || declaredSecret || sensitiveKey.containsMatchIn(key)) {
            REDACTED
        } else {
            val redacted = CrashLogRedactor.redact(value)
            if (redacted != value) REDACTED else value
        }
    }

    /**
     * What execution history keeps of an action's result. Agent-folder text is replaced
     * with the file name and size, never the text itself.
     */
    fun sanitizeResult(
        actionName: String,
        params: Map<String, String>,
        resultData: String?
    ): String? {
        if (resultData == null) return null
        if (actionName.equals(FILE_TEXT_ACTION, ignoreCase = true)) {
            if (resultData.startsWith(FILE_TEXT_PREFIX)) return resultData
            return fileTextSummary(params["filename"].orEmpty(), resultData.toByteArray(Charsets.UTF_8).size)
        }
        if (isPageTextAction(actionName)) {
            if (resultData.startsWith(PAGE_TEXT_PREFIX)) return resultData
            return pageTextSummary(resultData)
        }
        return CrashLogRedactor.redact(resultData)
    }

    /** The only form of a read file that may be stored: its name and byte count. */
    fun fileTextSummary(filename: String, bytes: Int): String =
        FILE_TEXT_PREFIX + filename.ifBlank { "file" } + " ($bytes bytes)"

    /** The only form of page text that may be stored: the action and its character count. */
    fun pageTextSummary(text: String): String = PAGE_TEXT_PREFIX + text.length + " characters"

    fun sanitizeDescription(actionName: String, description: String): String =
        when {
            actionName.equals("SEND_EMAIL", ignoreCase = true) -> "Email action"
            // The description here is the raw chat message, and CrashLogRedactor's
            // patterns can't recognise a secret written in plain words.
            actionName == PLAN_GENERATION -> "Plan generation failed"
            ActionSchema.getAction(actionName)?.sensitiveParams?.isNotEmpty() == true ->
                SENSITIVE_ACTION_DESCRIPTION
            else -> CrashLogRedactor.redact(description)
        }
}
