package com.opendroid.ai.core.agent

import com.opendroid.ai.core.llm.LLMProviderFactory
import com.opendroid.ai.core.llm.LLMRequest
import com.opendroid.ai.core.llm.ProviderSelectionPolicy
import com.opendroid.ai.core.llm.ResponseFormat
import com.opendroid.ai.core.llm.error.LLMErrorMapper
import com.opendroid.ai.core.llm.error.LLMError
import com.opendroid.ai.core.llm.error.LLMException
import com.opendroid.ai.core.llm.prompts.AgentPrompts
import com.opendroid.ai.core.llm.prompts.UntrustedText
import com.opendroid.ai.data.models.Plan
import com.opendroid.ai.data.models.PlanStep
import com.opendroid.ai.data.models.StepStatus
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReEvaluationEngine @Inject constructor(
    private val llmProviderFactory: LLMProviderFactory
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Serializable
    data class ReEvalResult(
        val speech: String,
        val decision: String, // "CONTINUE" | "MODIFY" | "ABANDON"
        val updatedPlan: Plan? = null
    ) {
        /** Actions this answer would add to the plan: step actions and their fallbacks. */
        fun proposedActionNames(): List<String> {
            if (PlanContinuation.afterReEvaluation(decision) != PlanContinuation.Modify) return emptyList()
            return updatedPlan?.steps.orEmpty().flatMap { step ->
                listOf(step.action, step.fallback).filter { it.isNotBlank() }
            }
        }
    }

    suspend fun evaluateStepResult(
        originalGoal: String,
        completedSteps: List<PlanStep>,
        failedSteps: List<PlanStep>,
        remainingSteps: List<PlanStep>,
        planId: String
    ): ReEvalResult {
        return try {
            completeAndDecode(
                buildReEvalRequest(originalGoal, completedSteps, failedSteps, remainingSteps),
                actionNames = (completedSteps + failedSteps + remainingSteps).map { it.action }
            ) { cleaned -> json.decodeFromString<ReEvalResult>(cleaned) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: LLMException) {
            throw e
        } catch (e: Exception) {
            throw LLMErrorMapper.fromThrowable("Unknown provider", "", e)
        }
    }

    private fun cleanJsonString(raw: String): String {
        var content = raw.trim()
        if (content.startsWith("```json")) {
            content = content.removePrefix("```json")
        }
        if (content.endsWith("```")) {
            content = content.removeSuffix("```")
        }
        return content.trim()
    }

    /**
     * A malformed local plan is the only condition that may use a configured
     * alternate planner. Provider errors retain their existing retry/error
     * contract and never trigger a silent vendor switch. A fallback's answer that
     * adds high-impact actions counts as malformed, see [ProviderSelectionPolicy.acceptsOutput].
     */
    private suspend fun completeAndDecode(
        request: LLMRequest,
        actionNames: Collection<String>,
        decode: (String) -> ReEvalResult
    ): ReEvalResult {
        val providers = llmProviderFactory.getPlanningProviders(actionNames)
        var lastMalformed: LLMException? = null

        for ((index, provider) in providers.withIndex()) {
            val response = try {
                provider.complete(request)
            } catch (failure: LLMException) {
                if (ProviderSelectionPolicy.shouldEscalateMalformed(
                        failure.error,
                        index < providers.lastIndex
                    )
                ) {
                    lastMalformed = failure
                    continue
                }
                throw failure
            }

            try {
                val decoded = decode(cleanJsonString(response.content))
                if (ProviderSelectionPolicy.acceptsOutput(index > 0, decoded.proposedActionNames())) {
                    return decoded
                }
            } catch (_: Exception) {
                // Treated the same as an over-limit answer below.
            }
            lastMalformed = LLMErrorMapper.malformed(provider.name, response.model)
            if (index == providers.lastIndex) break
        }

        val activeProvider = providers.firstOrNull()?.name ?: "On-Device AI"
        if (lastMalformed == null) {
            throw LLMErrorMapper.safeFallbackUnavailable(
                activeProvider,
                providers.firstOrNull()?.availableModels?.firstOrNull().orEmpty()
            )
        }
        when (ProviderSelectionPolicy.terminalError(activeProvider, providers.size)) {
            LLMError.SafeFallbackUnavailable ->
                throw LLMErrorMapper.safeFallbackUnavailable(activeProvider, lastMalformed.model)
            else -> throw lastMalformed
        }
    }
}

private val reEvalJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

/**
 * The re-check's user turn. The goal is the user's request. Everything the phone produced or
 * the model wrote about the steps (descriptions, params, results, errors) is fenced as
 * untrusted text, with results and errors kept apart from the step list.
 */
internal fun buildReEvalInput(
    originalGoal: String,
    completedSteps: List<PlanStep>,
    failedSteps: List<PlanStep>,
    remainingSteps: List<PlanStep>
): String {
    fun plain(steps: List<PlanStep>) = steps.map { it.copy(result = null, error = null) }
    val outcomeSteps = completedSteps + failedSteps
    val outcomes = outcomeSteps.joinToString("\n") { step ->
        "${step.stepId} ${step.status}: " +
            (step.result ?: step.error ?: "(nothing)").lines().joinToString(" ")
    }
    // A file the agent read is third-party text like a page, so it carries its own label.
    val source = if (outcomeSteps.any { it.action.equals("AGENT_FOLDER_READ", ignoreCase = true) }) {
        "file text"
    } else {
        "step results"
    }
    return listOf(
        "Goal: ${UntrustedText.sanitize(originalGoal, 500)}",
        "Completed steps:\n" + UntrustedText.fence("plan steps", reEvalJson.encodeToString(plain(completedSteps))),
        "Failed steps:\n" + UntrustedText.fence("plan steps", reEvalJson.encodeToString(plain(failedSteps))),
        "Remaining steps:\n" + UntrustedText.fence("plan steps", reEvalJson.encodeToString(plain(remainingSteps))),
        "What happened in each finished step:\n" + UntrustedText.fence(source, outcomes)
    ).joinToString("\n\n")
}

/** The whole re-check request: the fixed prompt, and one user turn that only [buildReEvalInput] writes. */
internal fun buildReEvalRequest(
    originalGoal: String,
    completedSteps: List<PlanStep>,
    failedSteps: List<PlanStep>,
    remainingSteps: List<PlanStep>
): LLMRequest = LLMRequest(
    systemPrompt = AgentPrompts.REEVAL_SYSTEM_PROMPT,
    messages = listOf(
        com.opendroid.ai.data.models.ChatMessage(
            id = java.util.UUID.randomUUID().toString(),
            text = buildReEvalInput(originalGoal, completedSteps, failedSteps, remainingSteps),
            sender = com.opendroid.ai.data.models.ChatMessage.Sender.USER
        )
    ),
    temperature = 0.0f,
    maxTokens = 1000,
    responseFormat = ResponseFormat.JSON
)
