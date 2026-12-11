package com.opendroid.ai.core.agent

import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.core.security.FakeBiometricGate
import com.opendroid.ai.core.security.GateResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GatedActionEnforcementTest {

    @Test fun `an empty gated set asks for no fingerprint and refuses nothing`() = runBlocking {
        val gate = FakeBiometricGate()

        assertNull(gate.refusalForGatedAction("OPEN_APP", emptySet()))
        assertEquals(0, gate.calls)
    }

    @Test fun `a gated action with an allowed fingerprint has no refusal`() = runBlocking {
        val gate = FakeBiometricGate(GateResult.Allowed)

        assertNull(gate.refusalForGatedAction("DELETE_FILE", setOf("DELETE_FILE")))
        assertEquals(1, gate.calls)
    }

    @Test fun `a gated action refused by the fingerprint is a Declined hard stop`() = runBlocking {
        val gate = FakeBiometricGate(GateResult.Denied("Your fingerprints changed"))

        val refusal = gate.refusalForGatedAction("DELETE_FILE", setOf("DELETE_FILE"))

        assertTrue(refusal is ActionResult.Declined)
        assertTrue(refusal!!.error!!.startsWith(com.opendroid.ai.core.guard.ActionGuard.STOP_PREFIX))
        assertTrue(refusal.error!!.contains("Your fingerprints changed"))
        assertEquals(1, gate.calls)
    }

    @Test fun `an action outside the gated set never calls the gate`() = runBlocking {
        val gate = FakeBiometricGate(GateResult.Denied("should not be asked"))

        assertNull(gate.refusalForGatedAction("SCROLL", setOf("DELETE_FILE")))
        assertEquals(0, gate.calls)
    }
}
