package com.opendroid.ai.core.agent

import com.opendroid.ai.data.models.Plan
import com.opendroid.ai.data.models.PlanStep
import com.opendroid.ai.data.models.StepStatus
import java.security.MessageDigest

/**
 * Ties one fingerprint approval to the exact plan the user looked at. The hash covers the
 * ordered steps (action, parameters, description, fallback, dependencies). Nothing the model,
 * a web page, the database or the Plan tab does afterwards can change what runs without the
 * hash changing, and a changed hash stops the run (see [ApprovalLedger.verify]).
 */
object PlanHash {

    /** Hash of one step's instructions. Run state (status, result, error) is not part of it. */
    fun step(step: PlanStep): String {
        val out = StringBuilder()
        field(out, step.stepId)
        field(out, step.order.toString())
        field(out, step.action)
        field(out, step.description)
        field(out, step.fallback)
        field(out, step.dependsOn.joinToString("\u0001"))
        step.params.toSortedMap().forEach { (k, v) ->
            field(out, k)
            field(out, v)
        }
        return sha256(out.toString())
    }

    /** What a step that has already run must still be: same place, same action. */
    fun shape(step: PlanStep): String = sha256("${step.stepId}\u0000${step.order}\u0000${step.action}")

    /** Hash of the whole ordered plan. */
    fun plan(steps: List<PlanStep>): String =
        sha256(steps.sortedBy { it.order }.joinToString("\u0002") { step(it) })

    // Length-prefixed, so no value can imitate a field boundary.
    private fun field(out: StringBuilder, value: String) {
        out.append(value.length).append(':').append(value).append('\u0003')
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

/**
 * Remembers the one approval that is in force: the plan id, the hash of the steps the user
 * saw when the fingerprint was Allowed, and when. An approval is for one run: it expires
 * [EXPIRY_MS] after it was given if the run has not started, and [clear] ends it with the run.
 */
class ApprovalLedger(private val clock: () -> Long = System::currentTimeMillis) {

    private class Approved(
        val planId: String,
        val planHash: String,
        val order: List<String>,
        val stepHashes: Map<String, String>,
        val shapes: Map<String, String>,
        val approvedAt: Long,
        var started: Boolean
    )

    sealed class Start {
        object Ok : Start()
        object NotApproved : Start()
        object Expired : Start()
    }

    sealed class Verdict {
        object Ok : Verdict()
        object NoApproval : Verdict()
        data class Changed(val reason: String) : Verdict()
    }

    private var approved: Approved? = null

    /** Called only after the fingerprint gate said Allowed. [shown] is the plan the card showed. */
    @Synchronized
    fun record(shown: Plan) {
        approved = Approved(
            planId = shown.planId,
            planHash = PlanHash.plan(shown.steps),
            order = shown.steps.sortedBy { it.order }.map { it.stepId },
            stepHashes = shown.steps.associate { it.stepId to PlanHash.step(it) },
            shapes = shown.steps.associate { it.stepId to PlanHash.shape(it) },
            approvedAt = clock(),
            started = false
        )
    }

    /** The hash stored for [planId], or null when nothing is approved for it. */
    @Synchronized
    fun hashFor(planId: String): String? = approved?.takeIf { it.planId == planId }?.planHash

    /** Starts the run the approval is for. A run already started (a resume after a model error) stays Ok. */
    @Synchronized
    fun begin(planId: String): Start {
        val a = approved?.takeIf { it.planId == planId } ?: return Start.NotApproved
        if (a.started) return Start.Ok
        if (clock() - a.approvedAt > EXPIRY_MS) {
            approved = null
            return Start.Expired
        }
        a.started = true
        return Start.Ok
    }

    /**
     * Run before every step. Steps that have not run must be exactly what was approved; steps
     * that have run must still be in their place. Anything else is a change after approval.
     */
    @Synchronized
    fun verify(live: Plan?): Verdict {
        val a = approved ?: return Verdict.NoApproval
        if (live == null || live.planId != a.planId) return Verdict.Changed("The plan is not the one you approved.")
        val steps = live.steps.sortedBy { it.order }
        if (steps.map { it.stepId } != a.order) return Verdict.Changed("The steps were added, removed or reordered.")
        for (step in steps) {
            val ran = step.status == StepStatus.COMPLETED || step.status == StepStatus.FAILED
            val same = if (ran) PlanHash.shape(step) == a.shapes[step.stepId]
            else PlanHash.step(step) == a.stepHashes[step.stepId]
            if (!same) return Verdict.Changed("A step was changed.")
        }
        return Verdict.Ok
    }

    @Synchronized
    fun clear() {
        approved = null
    }

    companion object {
        const val EXPIRY_MS: Long = 10 * 60 * 1000L

        const val CHANGED_MESSAGE =
            "The plan changed after you approved it, so I stopped before running anything more. " +
                "Please look at it again and approve it with your fingerprint."
        const val EXPIRED_MESSAGE =
            "That approval ran out after 10 minutes without being used. Please approve the plan again."
        const val NOT_APPROVED_MESSAGE =
            "I have no fingerprint approval for this plan, so I did not run it."
    }
}
