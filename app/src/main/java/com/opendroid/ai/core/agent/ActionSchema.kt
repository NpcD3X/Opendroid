package com.opendroid.ai.core.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

data class ActionDefinition(
    val name: String,
    val description: String,
    val params: List<ParamDefinition>,
    val examples: List<String>,
    val category: ActionCategory,
    val isSimple: Boolean = true,
    /** Optional explicit routing risk; unspecified values use catalog policy. */
    val risk: ActionRisk = ActionRisk.UNSPECIFIED,
    /** Params that must never reach unencrypted storage; see [PlanPrivacy]. */
    val sensitiveParams: Set<String> = emptySet()
)

data class ParamDefinition(
    val name: String,
    val type: ParamType,
    val required: Boolean,
    val description: String,
    val enumValues: List<String> = emptyList(),
    val defaultValue: Any? = null,
    /** A required file path, which can't be blank: a blank path means the workspace root. */
    val isPath: Boolean = false
)

enum class ParamType { STRING, INT, BOOLEAN, ENUM }

enum class ActionCategory {
    SYSTEM, COMMUNICATION, PRODUCTIVITY,
    INFORMATION, TRANSPORT, MEDIA,
    SHOPPING, FINANCE, SMART_HOME,
    MACRO, ADVANCED, AGENT, NOTIFICATION,
    SOCIAL
}

object ActionSchema {

    private val FULL_DEFINITIONS = listOf(

        ActionDefinition(
            name = "OPEN_APP",
            description = "Opens any installed app on the device",
            params = listOf(ParamDefinition("appName", ParamType.STRING, true, "Name of the app to open")),
            examples = listOf("open instagram", "open whatsapp", "launch camera", "start spotify"),
            category = ActionCategory.SYSTEM
        ),
        ActionDefinition(
            name = "CLICK_TEXT",
            description = "Clicks on screen element by visible text",
            params = listOf(ParamDefinition("text", ParamType.STRING, true, "Text to click on")),
            examples = listOf("click on Settings"),
            category = ActionCategory.ADVANCED
        ),
        ActionDefinition(
            name = "CLICK_ID",
            description = "Clicks on screen element by view ID",
            params = listOf(ParamDefinition("viewId", ParamType.STRING, true, "View ID to click")),
            examples = listOf("click button with id"),
            category = ActionCategory.ADVANCED
        ),
        ActionDefinition(
            name = "TYPE_TEXT",
            description = "Types text into a field found by search text",
            params = listOf(
                ParamDefinition("searchText", ParamType.STRING, true, "Text to find the field"),
                ParamDefinition("content", ParamType.STRING, true, "Content to type")
            ),
            examples = listOf("type in search box"),
            category = ActionCategory.ADVANCED,
            // What gets typed may be a password or code: never kept in stored plans or history.
            sensitiveParams = setOf("content")
        ),
        ActionDefinition(
            name = "SEARCH",
            description = "Searches in Firefox's own search field: finds the field, types the query, presses Enter, waits and reads the page text",
            params = listOf(ParamDefinition("query", ParamType.STRING, true, "The words to search for (1-200 characters, never a web address)")),
            examples = listOf("search for the weather in Oslo"),
            category = ActionCategory.ADVANCED,
            // The words searched for are never kept in stored plans or history.
            sensitiveParams = setOf("query")
        ),
        ActionDefinition(
            name = "SCROLL",
            description = "Scrolls the screen",
            params = listOf(ParamDefinition("direction", ParamType.ENUM, true, "Scroll direction", listOf("forward", "backward"))),
            examples = listOf("scroll down", "scroll up"),
            category = ActionCategory.ADVANCED
        ),
        ActionDefinition(
            name = "GET_SCREEN_TEXT",
            description = "Reads all visible text on screen",
            params = emptyList(),
            examples = listOf("read screen text", "get screen content"),
            category = ActionCategory.ADVANCED
        ),
        ActionDefinition(
            name = "PRESS_ENTER",
            description = """Performs the IME 'enter/search/go' action on the currently
                focused text field to submit it. ALWAYS use this after TYPE_TEXT or
                TYPE_ID when the goal is to run a search — typing text alone does not
                submit it.""",
            params = emptyList(),
            examples = listOf("press enter", "submit the search", "press search"),
            category = ActionCategory.ADVANCED
        ),
        ActionDefinition(
            name = "WAIT",
            description = """Pauses plan execution for a short duration. Use this right
                after OPEN_APP (or any app-launch step) so the app finishes loading
                before the next step tries to CLICK_TEXT/TYPE_TEXT into it — those
                actions look for UI elements once and fail if the app is still
                cold-starting. Capped at 10 seconds.""",
            params = listOf(
                ParamDefinition("durationMs", ParamType.INT, false, "Milliseconds to wait, max 10000", defaultValue = 2000)
            ),
            examples = listOf("wait 2 seconds", "wait for the app to load", "pause for a moment"),
            category = ActionCategory.ADVANCED
        ),
        ActionDefinition(
            name = "ASK_USER",
            description = "Asks user for missing information needed to complete task",
            params = listOf(
                ParamDefinition("question", ParamType.STRING, true, "Question to ask user"),
                ParamDefinition("options", ParamType.STRING, false, "Comma-separated options", defaultValue = "")
            ),
            examples = emptyList(),
            category = ActionCategory.AGENT
        ),
        ActionDefinition(
            name = "CHAT",
            description = "Responds conversationally without device action",
            params = listOf(ParamDefinition("response", ParamType.STRING, true, "Conversational response")),
            examples = listOf("how are you", "tell me a joke", "what can you do"),
            category = ActionCategory.AGENT
        ),
        ActionDefinition(
            name = "AGENT_FOLDER_LIST",
            description = "Lists the files in the agent's own folder with their sizes",
            params = emptyList(),
            examples = listOf("list my agent folder", "what files can you see"),
            category = ActionCategory.AGENT,
            risk = ActionRisk.READ_ONLY
        ),
        ActionDefinition(
            name = "AGENT_FOLDER_READ",
            description = "Reads one plain-text file (.txt or .md) from the agent's own folder",
            params = listOf(ParamDefinition("filename", ParamType.STRING, true, "Name of the file to read")),
            examples = listOf("read notes.txt", "open my plan.md"),
            category = ActionCategory.AGENT,
            risk = ActionRisk.READ_ONLY
        ),
        ActionDefinition(
            name = "AGENT_FOLDER_CREATE",
            description = "Creates one new plain-text file (.txt or .md) in the agent's own folder; it never overwrites",
            params = listOf(
                ParamDefinition("filename", ParamType.STRING, true, "Name of the new file"),
                ParamDefinition("content", ParamType.STRING, true, "Text to write")
            ),
            examples = listOf("save a note as notes.txt"),
            category = ActionCategory.AGENT,
            risk = ActionRisk.REVERSIBLE,
            // What is written may be personal: never kept in stored plans or history.
            sensitiveParams = setOf("content")
        )
    )

    /**
     * The only actions the agent knows about: the core set. Every list, prompt and lookup
     * below reads this, so the model is never even told that anything else exists. The
     * dispatcher refuses everything outside the core set on its own as well.
     */
    val ALL_ACTIONS: List<ActionDefinition> =
        FULL_DEFINITIONS.filter { it.name in com.opendroid.ai.core.guard.CoreActions.SCHEMA_NAMES }

    // ── Utility functions ───────────────────────────────

    /** Get all action names — inject into LLM prompt */
    fun getAllActionNames(): List<String> =
        ALL_ACTIONS.map { it.name }.sorted()

    /** Get action by name */
    fun getAction(name: String): ActionDefinition? =
        ALL_ACTIONS.find { it.name == name }

    /** Every param name any action declares in [ActionDefinition.sensitiveParams]. */
    val sensitiveParamNames: Set<String> by lazy {
        ALL_ACTIONS.flatMapTo(mutableSetOf()) { it.sensitiveParams }
    }

    fun riskForAction(actionName: String): ActionRisk =
        getAction(actionName)?.let(ActionRiskPolicy::forDefinition) ?: ActionRisk.SENSITIVE

    fun highestRisk(actionNames: Iterable<String>): ActionRisk =
        ActionRiskPolicy.highest(actionNames.map(::riskForAction))

    /** Check if action exists in schema */
    fun isValid(name: String): Boolean =
        ALL_ACTIONS.any { it.name == name }

    /** Get actions by category */
    fun getByCategory(category: ActionCategory): List<ActionDefinition> =
        ALL_ACTIONS.filter { it.category == category }

    /** Get simple actions (never need a plan) */
    fun getSimpleActions(): List<String> =
        ALL_ACTIONS.filter { it.isSimple }.map { it.name }

    /**
     * Build strict schema text for LLM prompt.
     * This is the key function — LLM gets typed schema and cannot invent actions.
     */
    fun buildLLMSchema(): String {
        val sb = StringBuilder()
        sb.appendLine("AVAILABLE ACTIONS:")
        sb.appendLine("You MUST pick from ONLY these actions. Any action NOT in this list is INVALID.")
        sb.appendLine()

        ActionCategory.values().forEach { category ->
            val categoryActions = ALL_ACTIONS.filter { it.category == category }
            if (categoryActions.isEmpty()) return@forEach

            sb.appendLine("── ${category.name} ──")

            categoryActions.forEach { action ->
                sb.appendLine("${action.name}:")
                sb.appendLine("  What: ${action.description}")

                if (action.params.isNotEmpty()) {
                    sb.appendLine("  Params:")
                    action.params.forEach { param ->
                        val req = if (param.required) "REQUIRED" else "optional"
                        val enumStr = if (param.enumValues.isNotEmpty())
                            " [${param.enumValues.joinToString("|")}]" else ""
                        val defStr = if (param.defaultValue != null)
                            " (default: ${param.defaultValue})" else ""
                        sb.appendLine("    - ${param.name} ($req)$enumStr: ${param.description}$defStr")
                    }
                } else {
                    sb.appendLine("  Params: none")
                }

                if (action.examples.isNotEmpty()) {
                    sb.appendLine("  Triggers: ${action.examples.take(3).joinToString(", ")}")
                }
                sb.appendLine()
            }
        }

        sb.appendLine("TOTAL: ${ALL_ACTIONS.size} actions available.")
        sb.appendLine("ANY action NOT in this list = INVALID. Use CHAT for unsupported requests.")
        return sb.toString()
    }

    /**
     * Build compact schema for PlanningPrompts (grouped by category with params).
     */
    fun buildPlanningSchema(): String {
        val sb = StringBuilder()
        var categoryIndex = 1

        ActionCategory.values().forEach { category ->
            val categoryActions = ALL_ACTIONS.filter { it.category == category }
            if (categoryActions.isEmpty()) return@forEach

            sb.appendLine("$categoryIndex. ${category.name}")
            categoryActions.forEach { action ->
                val paramStr = if (action.params.isEmpty()) "{}"
                else "{${action.params.joinToString(", ") { p ->
                    val enumHint = if (p.enumValues.isNotEmpty()) " (${p.enumValues.joinToString("|")})" else ""
                    "${p.name}: String$enumHint"
                }}}"
                sb.appendLine("   - ${action.name} $paramStr")
            }
            sb.appendLine()
            categoryIndex++
        }

        return sb.toString()
    }

    /**
     * Validate LLM response params against schema.
     * Returns both validation result AND params with defaults applied.
     */
    fun validateParams(
        actionName: String,
        params: Map<String, Any>
    ): Pair<ValidationResult, Map<String, Any>> {
        val definition = getAction(actionName)
            ?: return Pair(ValidationResult.InvalidAction(actionName), params)

        val enrichedParams = params.toMutableMap()
        val missingRequired = mutableListOf<String>()
        // Kept apart from missing params: a default must never stand in for a value
        // the model did give, because the handler would still receive the bad value.
        val invalid = mutableListOf<ValidationResult.InvalidParam>()

        definition.params.forEach { paramDef ->
            val given = enrichedParams[paramDef.name]
            // A placeholder the model left in, such as "..." or an unresolved "{{s1}}", is
            // not a value: sent as a message it would go out as that literal text.
            val value = if (paramDef.required && paramDef.type == ParamType.STRING &&
                given is String && isPlaceholderValue(given)) {
                enrichedParams.remove(paramDef.name)
                null
            } else {
                given
            }

            when {
                // Param provided — validate enum if needed
                value != null -> {
                    if (paramDef.isPath && paramDef.required && value.toString().isBlank()) {
                        missingRequired.add(paramDef.name)
                    }
                    if (paramDef.type == ParamType.ENUM &&
                        paramDef.enumValues.isNotEmpty()) {
                        val strValue = value.toString().lowercase()
                        val validValues = paramDef.enumValues.map { it.lowercase() }
                        if (!validValues.contains(strValue)) {
                            val fixed = fixEnumValue(strValue, paramDef.enumValues)
                            if (fixed != null) {
                                enrichedParams[paramDef.name] = fixed
                            } else {
                                invalid.add(
                                    ValidationResult.InvalidParam(paramDef.name, value.toString(), paramDef.enumValues)
                                )
                            }
                        }
                    }
                }

                // Param missing but has default — apply default
                paramDef.defaultValue != null -> {
                    enrichedParams[paramDef.name] = paramDef.defaultValue
                }

                // Param missing, no default, required — error
                paramDef.required -> {
                    missingRequired.add(paramDef.name)
                }

                // Param missing, not required, no default — ok
                else -> { /* skip */ }
            }
        }

        return when {
            invalid.isNotEmpty() -> Pair(invalid.first(), enrichedParams)
            missingRequired.isEmpty() -> Pair(ValidationResult.Valid, enrichedParams)
            else -> Pair(ValidationResult.MissingParams(missingRequired), enrichedParams)
        }
    }

    private val PLACEHOLDER_LITERALS = setOf("null", "...", "…")
    private val BARE_PLACEHOLDER = Regex("""^(<[^<>]*>|\[[^\[\]]*])$""")
    // {{s1}}, ${s1}, $$anyId, or $sN: the forms models write for another step's output.
    private val UNRESOLVED_REFERENCE = Regex("\\{\\{.*?\\}\\}|\\\$\\{[^}]*\\}|\\\$\\\$\\w+|\\\$s\\d+\\b")

    /**
     * Whether [value] is filler rather than a real value: blank, "null", "...", a bare
     * "<message>" or "[s1.result]", or a step reference that resolution left in place.
     * A JSON array or object, such as CREATE_MACRO's steps, is structured data and never
     * a placeholder, even when it contains step references meant for a later run.
     */
    internal fun isPlaceholderValue(value: String): Boolean {
        val trimmed = value.trim()
        if (isJsonStructure(trimmed)) return false
        return trimmed.isEmpty() ||
            trimmed.lowercase() in PLACEHOLDER_LITERALS ||
            BARE_PLACEHOLDER.matches(trimmed) ||
            UNRESOLVED_REFERENCE.containsMatchIn(trimmed)
    }

    // An object, or a non-empty array of objects. The parser reads an unquoted "[s1.result]"
    // as an array of one literal, so a bare array of primitives stays a placeholder.
    private fun isJsonStructure(value: String): Boolean {
        if (!(value.startsWith("[") || value.startsWith("{"))) return false
        return when (val element = runCatching { Json.parseToJsonElement(value) }.getOrNull()) {
            is JsonObject -> true
            is JsonArray -> element.isNotEmpty() && element.all { it is JsonObject }
            else -> false
        }
    }

    /** Fix minor enum value variations */
    private fun fixEnumValue(input: String, validValues: List<String>): String? {
        // Exact match (case-insensitive)
        validValues.find { it.lowercase() == input.lowercase() }?.let { return it }

        // Common synonyms
        val synonyms = mapOf(
            "yes" to "on", "enable" to "on", "enabled" to "on", "activate" to "on",
            "true" to "on", "start" to "on",
            "no" to "off", "disable" to "off", "disabled" to "off", "deactivate" to "off",
            "false" to "off", "stop" to "off",
            "switch" to "toggle", "flip" to "toggle", "change" to "toggle"
        )

        val synonym = synonyms[input.lowercase()]
        return validValues.find { it.lowercase() == synonym?.lowercase() }
    }

    /** Apply default values for missing params */
    fun applyDefaults(actionName: String, params: Map<String, Any>): Map<String, Any> {
        val definition = getAction(actionName) ?: return params
        val result = params.toMutableMap()
        definition.params.forEach { paramDef ->
            if (!result.containsKey(paramDef.name) && paramDef.defaultValue != null) {
                result[paramDef.name] = paramDef.defaultValue
            }
        }
        return result
    }

    sealed class ValidationResult {
        object Valid : ValidationResult()
        data class InvalidAction(val name: String) : ValidationResult()
        data class MissingParams(val params: List<String>) : ValidationResult()
        data class InvalidParam(val param: String, val value: String, val options: List<String>) : ValidationResult()
    }
}
