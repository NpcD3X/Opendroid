package com.opendroid.ai.core.guard

import com.opendroid.ai.accessibility.OpenDroidAccessibilityService
import com.opendroid.ai.actions.base.Action
import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.core.storage.AgentFolder
import android.content.Context
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The checks that run before and after every action: stop switch, step limit, the
 * foreground/window gate, and the action log. A refusal is an [ActionResult.Declined], which
 * the agent loop treats as a hard stop: no retry, no fallback, no model asked what to do next.
 */
@Singleton
class ActionGuard internal constructor(private val store: ActionLogStore) {

    @Inject
    constructor(provider: ActionLogStore.Provider) : this(provider.store)


    /** Replaced in tests. In the app it asks the accessibility service. */
    @Volatile
    var gate: () -> ScreenGate.Decision = {
        OpenDroidAccessibilityService.getInstance()?.currentGate()
            ?: ScreenGate.Decision.Paused("The accessibility service is not running, so I stopped.")
    }

    @Volatile private var stopped = false
    private val steps = AtomicInteger(0)

    /** Called when a plan starts running: clears the stop switch and the step counter. */
    fun beginTask() {
        stopped = false
        steps.set(0)
    }

    /** The stop switch. Nothing runs after this until the next task starts. */
    fun stop() {
        stopped = true
    }

    /** Runs [block] only if every check passes, then records and judges the result. */
    suspend fun run(action: String, params: Map<String, String>, block: suspend () -> ActionResult): ActionResult {
        check(action)?.let { return it }
        return after(action, params, block())
    }

    /** Null means "go ahead"; otherwise the reason the action must not run. */
    fun check(action: String): ActionResult.Declined? {
        val refusal = refusalFor(action)
        if (refusal != null) log(action, "blocked", refusal)
        return refusal?.let { ActionResult.Declined(STOP_PREFIX + it) }
    }

    private fun refusalFor(action: String): String? {
        if (stopped) return "You pressed stop."
        if (steps.incrementAndGet() > MAX_STEPS) return "I reached the limit of $MAX_STEPS steps for one task."
        if (action in CoreActions.SCREEN_ACTIONS) {
            val decision = gate()
            if (decision is ScreenGate.Decision.Paused) return decision.reason
        }
        return null
    }

    /** Records the outcome. A failed open-app or typing step is a hard stop, never retried another way. */
    fun after(action: String, params: Map<String, String>, result: ActionResult): ActionResult {
        val pkg = (gate() as? ScreenGate.Decision.Allowed)?.packageName
        val bytes = (result as? ActionResult.Success)?.dataMap?.get("bytes").orEmpty()
        val detail = when (action) {
            "TYPE_TEXT" -> "chars=${params["content"]?.length ?: 0}"
            // File name and size only: the folder's text is never logged.
            "AGENT_FOLDER_READ", "AGENT_FOLDER_CREATE" ->
                "file=${AgentFolder.logName(params["filename"])} bytes=$bytes"
            "AGENT_FOLDER_LIST" -> "count=${(result as? ActionResult.Success)?.dataMap?.get("count").orEmpty()}"
            else -> ""
        }
        log(action, if (result.success) "ok" else "failed", detail, pkg)
        val hardStop = !result.success && (action == "TYPE_TEXT" || action == "OPEN_APP")
        return if (hardStop) {
            val why = if (action == "TYPE_TEXT") {
                "I could not put the text into the field. I did not open the keyboard or use the clipboard instead."
            } else {
                result.error ?: "I could not open that app."
            }
            ActionResult.Declined(STOP_PREFIX + why)
        } else {
            result
        }
    }

    private fun log(action: String, outcome: String, detail: String, pkg: String? = null) {
        store.append(action, pkg, outcome, detail)
    }

    companion object {
        const val MAX_STEPS = 25
        const val STOP_PREFIX = "Stopped: "
    }
}

/** Wraps a core handler so the guard runs around it. */
class GuardedAction(private val delegate: Action, private val guard: ActionGuard) : Action {
    override val name: String get() = delegate.name

    override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
        return guard.run(name, params) { delegate.execute(params, context) }
    }
}
