package com.opendroid.ai.core.guard

import kotlinx.coroutines.delay

/**
 * What happens when the screen is not exactly one allowed Firefox window. The run PAUSES: no step
 * runs and nothing on the screen is read (only window package names are looked at, to see when
 * Firefox is back). It resumes only when [ScreenGate] allows the screen again, and STOPS when
 * the pause lasts [timeoutMs], when stop is pressed, or when the phone is locked or its screen is off.
 */
class ScreenWait(
    val timeoutMs: Long = PAUSE_TIMEOUT_MS,
    val pollMs: Long = POLL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) }
) {
    sealed class Outcome {
        data class Allowed(val packageName: String) : Outcome()
        data class Stop(val reason: String) : Outcome()
    }

    suspend fun await(
        gate: () -> ScreenGate.Decision,
        locked: () -> Boolean,
        stopped: () -> Boolean,
        onPaused: (String) -> Unit,
        onResumed: () -> Unit
    ): Outcome {
        var decision = gate()
        if (decision is ScreenGate.Decision.Allowed) return Outcome.Allowed(decision.packageName)
        if (locked()) return Outcome.Stop(LOCKED)
        val startedAt = clock()
        onPaused((decision as ScreenGate.Decision.Paused).reason)
        while (true) {
            if (stopped()) return Outcome.Stop(STOPPED)
            sleep(pollMs)
            if (stopped()) return Outcome.Stop(STOPPED)
            if (locked()) return Outcome.Stop(LOCKED)
            decision = gate()
            if (decision is ScreenGate.Decision.Allowed) {
                onResumed()
                return Outcome.Allowed(decision.packageName)
            }
            if (clock() - startedAt >= timeoutMs) return Outcome.Stop(TIMED_OUT)
        }
    }

    companion object {
        const val PAUSE_TIMEOUT_MS = 60_000L
        const val POLL_MS = 500L
        const val STOPPED = "You pressed stop."
        const val LOCKED = "The screen was locked, so I stopped."
        const val TIMED_OUT = "Firefox was not back in front after 60 seconds, so I stopped."
        const val PAUSED_PREFIX = "Paused: "
    }
}
