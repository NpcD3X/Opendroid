package com.opendroid.ai.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TryAgainTrackerTest {

    private val tryAgain = GateResult.Denied(AndroidBiometricGate.TRY_AGAIN_MESSAGE)
    private val withHint = GateResult.Denied(AndroidBiometricGate.TRY_AGAIN_MESSAGE + AndroidBiometricGate.CLEAR_DATA_HINT)

    @Test fun `the first two try-again denials are unchanged`() {
        val t = TryAgainTracker()
        assertEquals(tryAgain, t.record(tryAgain))
        assertEquals(tryAgain, t.record(tryAgain))
    }

    @Test fun `from the third in a row the message says clearing the data resets it`() {
        val t = TryAgainTracker()
        repeat(2) { t.record(tryAgain) }

        assertEquals(withHint, t.record(tryAgain))
        assertEquals(withHint, t.record(tryAgain))
        val text = (t.record(tryAgain) as GateResult.Denied).message
        assertTrue(text.contains("clearing this app's data resets it"))
        assertTrue(text.startsWith(AndroidBiometricGate.TRY_AGAIN_MESSAGE))
    }

    @Test fun `a success resets the count`() {
        val t = TryAgainTracker()
        repeat(2) { t.record(tryAgain) }

        assertEquals(GateResult.Allowed, t.record(GateResult.Allowed))

        assertEquals(tryAgain, t.record(tryAgain))
        assertEquals(tryAgain, t.record(tryAgain))
        assertEquals(withHint, t.record(tryAgain))
    }

    @Test fun `any other outcome ends the row`() {
        listOf(
            GateResult.Denied("Cancelled."),
            GateResult.Denied(AndroidBiometricGate.LOCKED_MESSAGE),
            GateResult.Denied(AndroidBiometricGate.TIMEOUT_MESSAGE)
        ).forEach { other ->
            val t = TryAgainTracker()
            repeat(2) { t.record(tryAgain) }

            assertEquals(other, t.record(other))

            assertEquals(other.toString(), tryAgain, t.record(tryAgain))
        }
    }

    @Test fun `the hint is only on the try-again message, never on other denials`() {
        val t = TryAgainTracker()
        repeat(5) { t.record(tryAgain) }
        val cancelled = GateResult.Denied("Cancelled.")

        assertEquals(cancelled, t.record(cancelled))
        assertFalse(AndroidBiometricGate.TRY_AGAIN_MESSAGE.contains("clearing"))
    }

    @Test fun `the count lives in the tracker only, so a new tracker starts at zero`() {
        val first = TryAgainTracker()
        repeat(3) { first.record(tryAgain) }

        assertEquals(tryAgain, TryAgainTracker().record(tryAgain))
    }

    @Test fun `the gate runs every result through the tracker`() {
        val dir = listOf(java.io.File("."), java.io.File("app")).first { java.io.File(it, "src/main").isDirectory }
        val gate = java.io.File(dir, "src/main/java/com/opendroid/ai/core/security/AndroidBiometricGate.kt").readText()

        assertTrue(gate.contains("tryAgainTracker.record(authorizeOnce(reason))"))
    }
}
