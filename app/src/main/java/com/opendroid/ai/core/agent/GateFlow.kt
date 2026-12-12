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
 * A parameter whose value is longer than [CONFIRM_VALUE_CAP] cannot be shown in full, so the
 * step is refused rather than approved on a cut-off view. Returns the plain refusal message
 * (naming the parameter), or null when every value fits. Measured on the raw value.
 */
internal fun tooLongToShow(params: Map<String, String>): String? {
    val name = params.entries.firstOrNull { it.value.length > CONFIRM_VALUE_CAP }?.key ?: return null
    return "The value of \"${visibleText(name)}\" is too long for me to show you in full, so I won't do it."
}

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
 * One parameter value as the user sees it on the confirmation card: the whole value when
 * it is at most [CONFIRM_VALUE_CAP] characters, otherwise the first [CONFIRM_VALUE_CAP]
 * and a marker with the exact number of characters left out. Line breaks are shown as a
 * visible symbol so a value cannot fake extra lines of the card.
 */
internal fun confirmValue(value: String): String {
    val shown = value.take(CONFIRM_VALUE_CAP)
    val cleaned = visibleText(shown).replace("\r\n", "\u23CE").replace('\n', '\u23CE').replace('\r', '\u23CE')
    val hidden = value.length - shown.length
    return when {
        hidden <= 0 -> cleaned
        hidden == 1 -> "$cleaned \u2026 [1 more character not shown]"
        else -> "$cleaned \u2026 [$hidden more characters not shown]"
    }
}

/** The text of the "Allow this step?" card. */
internal fun confirmationQuestion(description: String, action: String, params: Map<String, String>): String {
    val shown = params.entries.joinToString(", ") { "${visibleText(it.key)}=${confirmValue(it.value)}" }
    return "Allow this step? ${visibleText(description)}\nAction: $action" +
        (if (shown.isNotEmpty()) " ($shown)" else "") + "\nReply yes or no."
}
