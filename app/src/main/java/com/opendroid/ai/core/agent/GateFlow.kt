package com.opendroid.ai.core.agent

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
 * One parameter value as the user sees it on the confirmation card: the whole value when
 * it is at most [CONFIRM_VALUE_CAP] characters, otherwise the first [CONFIRM_VALUE_CAP]
 * and a marker with the exact number of characters left out. Line breaks are shown as a
 * visible symbol so a value cannot fake extra lines of the card.
 */
internal fun confirmValue(value: String): String {
    val shown = value.take(CONFIRM_VALUE_CAP)
    val cleaned = shown.replace("\r\n", "⏎").replace('\n', '⏎').replace('\r', '⏎')
    val hidden = value.length - shown.length
    return when {
        hidden <= 0 -> cleaned
        hidden == 1 -> "$cleaned … [1 more character not shown]"
        else -> "$cleaned … [$hidden more characters not shown]"
    }
}

/** The text of the "Allow this step?" card. */
internal fun confirmationQuestion(description: String, action: String, params: Map<String, String>): String {
    val shown = params.entries.joinToString(", ") { "${it.key}=${confirmValue(it.value)}" }
    return "Allow this step? $description\nAction: $action" +
        (if (shown.isNotEmpty()) " ($shown)" else "") + "\nReply yes or no."
}
