package com.opendroid.ai.core.security

import android.security.keystore.KeyPermanentlyInvalidatedException
import java.security.UnrecoverableKeyException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** What a Keystore problem means for the gate. */
internal enum class KeyFailure { LOCKED, TRY_AGAIN }

/**
 * Only a key that Android says is gone for good locks the gate: invalidated by a
 * fingerprint change ([KeyPermanentlyInvalidatedException]) or unrecoverable
 * ([UnrecoverableKeyException]), also when wrapped as a cause. Every other failure
 * (busy or restarting Keystore, I/O error, anything unknown) is a temporary
 * "try again", never an instruction to clear the app's data.
 */
internal fun classifyKeyFailure(error: Throwable): KeyFailure {
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth < MAX_CAUSE_DEPTH) {
        if (current is KeyPermanentlyInvalidatedException || current is UnrecoverableKeyException) {
            return KeyFailure.LOCKED
        }
        current = current.cause
        depth++
    }
    return KeyFailure.TRY_AGAIN
}

internal fun keyFailureMessage(error: Throwable): String = when (classifyKeyFailure(error)) {
    KeyFailure.LOCKED -> AndroidBiometricGate.LOCKED_MESSAGE
    KeyFailure.TRY_AGAIN -> AndroidBiometricGate.TRY_AGAIN_MESSAGE
}

private const val MAX_CAUSE_DEPTH = 5

/**
 * Runs gate calls one at a time. A call that has not finished after [timeoutMs] is
 * cancelled (which closes its prompt) and denied, so a prompt that never returns cannot
 * block the calls queued behind it. Always fails closed: a timeout is a denial.
 */
internal class TimedGate(private val timeoutMs: Long) {
    private val mutex = Mutex()

    suspend fun run(block: suspend () -> GateResult): GateResult = mutex.withLock {
        withTimeoutOrNull(timeoutMs) { block() }
            ?: GateResult.Denied(AndroidBiometricGate.TIMEOUT_MESSAGE)
    }
}

/**
 * Counts denials in a row that ended in the "try again" message, in memory only. From the
 * [threshold]-th one on, the message also says that clearing the app's data resets the gate.
 * Any other outcome (success, cancel, lock, timeout, ...) ends the row and resets the count.
 */
internal class TryAgainTracker(private val threshold: Int = 3) {
    private var streak = 0

    @Synchronized
    fun record(result: GateResult): GateResult {
        if (result is GateResult.Denied && result.message == AndroidBiometricGate.TRY_AGAIN_MESSAGE) {
            streak++
            return if (streak >= threshold) {
                GateResult.Denied(AndroidBiometricGate.TRY_AGAIN_MESSAGE + AndroidBiometricGate.CLEAR_DATA_HINT)
            } else {
                result
            }
        }
        streak = 0
        return result
    }
}
