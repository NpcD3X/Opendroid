package com.opendroid.ai.core.security

import android.security.keystore.KeyPermanentlyInvalidatedException
import java.io.IOException
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GateSupportTest {

    @Test fun `an invalidated or unrecoverable key locks the gate`() {
        assertEquals(KeyFailure.LOCKED, classifyKeyFailure(KeyPermanentlyInvalidatedException()))
        assertEquals(KeyFailure.LOCKED, classifyKeyFailure(UnrecoverableKeyException("gone")))
    }

    @Test fun `a lock reason wrapped as a cause still locks`() {
        assertEquals(
            KeyFailure.LOCKED,
            classifyKeyFailure(RuntimeException("outer", RuntimeException("mid", KeyPermanentlyInvalidatedException())))
        )
        assertEquals(
            KeyFailure.LOCKED,
            classifyKeyFailure(KeyStoreException("outer", UnrecoverableKeyException("inner")))
        )
    }

    @Test fun `every other failure is a temporary try again`() {
        listOf(
            RuntimeException("boom"),
            IOException("io"),
            KeyStoreException("keystore busy"),
            ProviderException("provider"),
            AEADBadTagException("tag"),
            IllegalStateException("state")
        ).forEach { assertEquals(it.toString(), KeyFailure.TRY_AGAIN, classifyKeyFailure(it)) }
    }

    @Test fun `a cause chain without a lock reason, even a looping one, is try again`() {
        val a = RuntimeException("a")
        val b = RuntimeException("b", a)
        a.initCause(b)
        assertEquals(KeyFailure.TRY_AGAIN, classifyKeyFailure(b))
    }

    @Test fun `only the lock reasons say to clear the app data`() {
        assertEquals(AndroidBiometricGate.LOCKED_MESSAGE, keyFailureMessage(UnrecoverableKeyException("x")))
        assertEquals(AndroidBiometricGate.TRY_AGAIN_MESSAGE, keyFailureMessage(KeyStoreException("busy")))
        assertTrue(AndroidBiometricGate.LOCKED_MESSAGE.contains("clear this app's data"))
        assertFalse(AndroidBiometricGate.TRY_AGAIN_MESSAGE.contains("clear", ignoreCase = true))
        assertTrue(AndroidBiometricGate.TRY_AGAIN_MESSAGE.contains("try again", ignoreCase = true))
    }

    @Test fun `a prompt that never returns is denied after the timeout`() = runBlocking {
        val gate = TimedGate(timeoutMs = 100)
        val cancelled = CompletableDeferred<Boolean>()

        val result = gate.run {
            try {
                awaitCancellation()
            } finally {
                cancelled.complete(true)
            }
        }

        assertEquals(GateResult.Denied(AndroidBiometricGate.TIMEOUT_MESSAGE), result)
        // The hung call was cancelled, which is what closes its prompt.
        assertTrue(cancelled.await())
    }

    @Test fun `a hung call does not block the next call`() = runBlocking {
        val gate = TimedGate(timeoutMs = 100)

        val hung = async { gate.run { awaitCancellation() } }
        delay(20)
        val next = async { gate.run { GateResult.Allowed } }

        assertEquals(GateResult.Denied(AndroidBiometricGate.TIMEOUT_MESSAGE), hung.await())
        assertEquals(GateResult.Allowed, next.await())
    }

    @Test fun `a call that finishes in time keeps its own result`() = runBlocking {
        val gate = TimedGate(timeoutMs = 1_000)
        assertEquals(GateResult.Allowed, gate.run { GateResult.Allowed })
        assertEquals(GateResult.Denied("no"), gate.run { GateResult.Denied("no") })
    }

    @Test fun `calls never overlap`() = runBlocking {
        val gate = TimedGate(timeoutMs = 5_000)
        val inside = AtomicInteger(0)
        val maxInside = AtomicInteger(0)

        val calls = (1..5).map {
            async {
                gate.run {
                    val now = inside.incrementAndGet()
                    maxInside.updateAndGet { old -> maxOf(old, now) }
                    delay(10)
                    inside.decrementAndGet()
                    GateResult.Allowed
                }
            }
        }
        calls.forEach { assertEquals(GateResult.Allowed, it.await()) }

        assertEquals(1, maxInside.get())
    }
}
