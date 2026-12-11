package com.opendroid.ai.core.security

/** Test double: the gate result is whatever the test sets, and every call is counted. */
class FakeBiometricGate(
    var result: GateResult = GateResult.Allowed
) : BiometricGate {
    var calls: Int = 0
        private set

    override suspend fun authorize(reason: String): GateResult {
        calls++
        return result
    }
}
