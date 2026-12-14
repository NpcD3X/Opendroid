package com.opendroid.ai.core.agent

import com.opendroid.ai.data.models.PlanStep
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lets one thing be in flight at a time: [tryStart] returns a release function, or null
 * while another holder has not released. Releasing twice is harmless. Used so a second tap
 * on Approve while the fingerprint prompt is open does nothing, instead of queuing a second
 * prompt.
 */
internal class SingleFlight {
    private val busy = AtomicBoolean(false)

    fun tryStart(): (() -> Unit)? {
        if (!busy.compareAndSet(false, true)) return null
        val held = AtomicBoolean(true)
        return { if (held.compareAndSet(true, false)) busy.set(false) }
    }
}

/**
 * Gate first, side effects after. Runs [gate]; only when it says yes does it call
 * [onAllowed] (cancel the task being replaced, claim a proposal, ...) and then [body].
 * A denied or cancelled prompt therefore changes nothing. Returns whether it ran.
 */
internal suspend fun runAfterGate(
    gate: suspend () -> Boolean,
    onAllowed: () -> Unit,
    body: suspend () -> Unit
): Boolean {
    if (!gate()) return false
    onAllowed()
    body()
    return true
}

/** Longest value the confirmation card shows before it says how much more there is. */
internal const val CONFIRM_VALUE_CAP = 500

/**
 * A parameter whose value is longer than [CONFIRM_VALUE_CAP] cannot be shown in full, so the
 * step is refused rather than approved on a cut-off view. Returns the plain refusal message
 * (naming the parameter), or null when every value fits. Measured on the raw value.
 */
internal fun tooLongToShow(params: Map<String, String>): String? {
    val name = params.entries.firstOrNull { it.value.length > CONFIRM_VALUE_CAP }?.key ?: return null
    return "The value of \"${visibleText(name)}\" is too long for me to show you in full, so I won't do it."
}

/**
 * The refusal for a plan with any step value too long to show in full, or null. Checked when
 * the plan is built, before the approval card exists, so a card never shows a cut-off value.
 */
internal fun planTooLongToShow(steps: List<PlanStep>): String? =
    steps.firstNotNullOfOrNull { tooLongToShow(it.params) }

/**
 * Bidirectional-control and zero-width characters change how text looks or hide it. On the
 * card each one is replaced by a visible marker such as [U+202E], so the user sees that it is
 * there instead of it silently reordering or hiding what they read.
 */
internal fun visibleText(text: String): String {
    val out = StringBuilder(text.length)
    for (ch in text) {
        if (isInvisibleFormatChar(ch)) out.append("[U+").append("%04X".format(ch.code)).append(']') else out.append(ch)
    }
    return out.toString()
}

internal fun isInvisibleFormatChar(ch: Char): Boolean {
    val c = ch.code
    return c == 0x00AD || c == 0x061C || c == 0x180E ||
        c in 0x200B..0x200F || // zero-width space/joiners, LRM, RLM
        c in 0x202A..0x202E || // embeddings and overrides
        c in 0x2060..0x2064 || // word joiner, invisible operators
        c in 0x2066..0x2069 || // isolates
        c == 0xFEFF
}

/**
 * ASK_USER and CHAT only talk to the user. They end the plan: the words go to the chat, nothing
 * waits for typed input, and the user's answer starts a new task with its own plan and fingerprint.
 */
internal fun endsPlanWithMessage(canonicalActionName: String): Boolean =
    canonicalActionName == "ASK_USER" || canonicalActionName == "DISPLAY_INFO"

/** The words an ASK_USER or CHAT step shows in the chat. */
internal fun handOffMessage(params: Map<String, String>): String =
    listOf("question", "message", "response", "text", "content", "info")
        .firstNotNullOfOrNull { params[it]?.takeIf(String::isNotBlank) }
        ?: "Please tell me what you want me to do."
