package com.opendroid.ai.core.security

/**
 * One gate for every action that can cost money, give the agent more power, or do damage.
 *
 * A caller may run its action only after [authorize] returns [GateResult.Allowed]. The
 * production gate only returns Allowed after an authenticated Keystore cipher has decrypted
 * a stored token, so a boolean flag or a saved preference can never open anything.
 */
interface BiometricGate {
    suspend fun authorize(reason: String): GateResult
}

sealed interface GateResult {
    /** The user authenticated with a fresh fingerprint; the action may run. */
    data object Allowed : GateResult

    /** Cancelled, failed, locked out, not enrolled, invalidated or unsupported: run nothing. */
    data class Denied(val message: String) : GateResult
}

/**
 * Runs [block] only for [GateResult.Allowed]. Anything else reports [onDenied] and returns
 * null, so the caller has no value to continue with. There is no fallback path.
 */
internal suspend fun <T> BiometricGate.runGated(
    reason: String,
    onDenied: suspend (String) -> Unit,
    block: suspend () -> T
): T? = when (val result = authorize(reason)) {
    GateResult.Allowed -> block()
    is GateResult.Denied -> {
        onDenied(result.message)
        null
    }
}
