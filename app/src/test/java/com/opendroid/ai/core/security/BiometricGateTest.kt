package com.opendroid.ai.core.security

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BiometricGateTest {

    private fun runs(gate: BiometricGate): Pair<Boolean, String?> {
        var ran = false
        var message: String? = null
        val value = runBlocking {
            gate.runGated("test action", onDenied = { message = it }) {
                ran = true
                "ran"
            }
        }
        assertEquals(if (ran) "ran" else null, value)
        return ran to message
    }

    @Test
    fun `only an allowed result runs the action`() {
        val (ran, message) = runs(FakeBiometricGate(GateResult.Allowed))

        assertTrue(ran)
        assertNull(message)
    }

    @Test
    fun `a cancelled prompt does not run the action`() {
        val (ran, message) = runs(FakeBiometricGate(GateResult.Denied(AndroidBiometricGate.CANCELLED_MESSAGE)))

        assertFalse(ran)
        assertEquals(AndroidBiometricGate.CANCELLED_MESSAGE, message)
    }

    @Test
    fun `a failed prompt does not run the action`() {
        val (ran, message) = runs(FakeBiometricGate(GateResult.Denied(AndroidBiometricGate.FAILED_MESSAGE)))

        assertFalse(ran)
        assertEquals(AndroidBiometricGate.FAILED_MESSAGE, message)
    }

    @Test
    fun `a lockout does not run the action`() {
        val (ran, message) = runs(FakeBiometricGate(GateResult.Denied(AndroidBiometricGate.LOCKED_OUT_MESSAGE)))

        assertFalse(ran)
        assertEquals(AndroidBiometricGate.LOCKED_OUT_MESSAGE, message)
    }

    @Test
    fun `a changed fingerprint that invalidated the key does not run the action`() {
        val (ran, message) = runs(FakeBiometricGate(GateResult.Denied(AndroidBiometricGate.LOCKED_MESSAGE)))

        assertFalse(ran)
        assertEquals(AndroidBiometricGate.LOCKED_MESSAGE, message)
    }

    @Test
    fun `an API below 28 does not run the action`() {
        val (ran, message) = runs(FakeBiometricGate(GateResult.Denied(AndroidBiometricGate.UNSUPPORTED_MESSAGE)))

        assertFalse(ran)
        assertEquals(AndroidBiometricGate.UNSUPPORTED_MESSAGE, message)
    }

    @Test
    fun `a second use asks again and a denial there still blocks`() {
        val gate = FakeBiometricGate(GateResult.Allowed)
        assertTrue(runs(gate).first)
        gate.result = GateResult.Denied(AndroidBiometricGate.CANCELLED_MESSAGE)

        assertFalse(runs(gate).first)
        assertEquals(2, gate.calls)
    }
}
