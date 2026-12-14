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

    /** Pause settings. Replaced in tests. */
    @Volatile
    var screenWait: ScreenWait = ScreenWait()

    /** True when the phone is locked or its screen is off. Replaced in tests. */
    @Volatile
    var deviceLocked: () -> Boolean = {
        OpenDroidAccessibilityService.getInstance()?.isDeviceLockedOrOff() ?: false
    }

    /** Told when a run pauses (with the reason) and when it resumes, so the chat can say so. */
    @Volatile var onPaused: (String) -> Unit = {}
    @Volatile var onResumed: () -> Unit = {}

    @Volatile private var stopped = false
    private val steps = AtomicInteger(0)

    /** Page text one task may keep (see [PageTextBudget]); reset when a task starts. */
    val pageBudget = com.opendroid.ai.core.llm.PageTextBudget()

    /** Called when a plan starts running: clears the stop switch, the step counter and the page text budget. */
    fun beginTask() {
        stopped = false
        steps.set(0)
        pageBudget.reset()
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

    /** Null means "go ahead"; otherwise the reason the action must not run. May pause first. */
    suspend fun check(action: String): ActionResult.Declined? {
        val refusal = refusalFor(action, countStep = true)
        if (refusal != null) log(action, "blocked", refusal)
        return refusal?.let { ActionResult.Declined(STOP_PREFIX + it) }
    }

    /**
     * The same checks for a part of one step (SEARCH finds the field, types, presses Enter and reads
     * as four parts): stop, pause and lock are checked again before each part, but the step is
     * counted once, by [check], when the whole step began.
     */
    suspend fun checkPart(action: String): ActionResult.Declined? {
        val refusal = refusalFor(action, countStep = false)
        if (refusal != null) log(action, "blocked", refusal)
        return refusal?.let { ActionResult.Declined(STOP_PREFIX + it) }
    }

    private suspend fun refusalFor(action: String, countStep: Boolean): String? {
        if (stopped) return "You pressed stop."
        if (countStep && steps.incrementAndGet() > MAX_STEPS) return "I reached the limit of $MAX_STEPS steps for one task."
        if (action in CoreActions.SCREEN_ACTIONS) {
            // Another app, the shade, an overlay, split screen or a call pauses the run: nothing is
            // read and no step runs until Firefox alone is back. Checked before EVERY step.
            val outcome = screenWait.await(gate, deviceLocked, { stopped }, onPaused, onResumed)
            if (outcome is ScreenWait.Outcome.Stop) return outcome.reason
        }
        return null
    }

    /** Records the outcome. A failed open-app or typing step is a hard stop, never retried another way. */
    fun after(action: String, params: Map<String, String>, result: ActionResult): ActionResult {
        record(action, params, result)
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

    /** Writes one line to the action log (action, outcome, counts only; never text). */
    fun record(action: String, params: Map<String, String>, result: ActionResult) {
        val pkg = (gate() as? ScreenGate.Decision.Allowed)?.packageName
        val bytes = (result as? ActionResult.Success)?.dataMap?.get("bytes").orEmpty()
        val detail = when (action) {
            "TYPE_TEXT" -> "chars=${params["content"]?.length ?: 0}"
            // The number of characters only: the words searched for are never logged.
            "SEARCH" -> "chars=${params["query"]?.length ?: 0}"
            // File name and size only: the folder's text is never logged.
            "AGENT_FOLDER_READ", "AGENT_FOLDER_CREATE" ->
                "file=${AgentFolder.logName(params["filename"])} bytes=$bytes"
            "AGENT_FOLDER_LIST" -> "count=${(result as? ActionResult.Success)?.dataMap?.get("count").orEmpty()}"
            else -> ""
        }
        log(action, if (result.success) "ok" else "failed", detail, pkg)
    }

    private fun log(action: String, outcome: String, detail: String, pkg: String? = null) {
        store.append(action, pkg, outcome, detail)
    }

    companion object {
        /** One task's hard cap: the same as the planner's, so a plan that was approved can always finish. */
        const val MAX_STEPS = 30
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
