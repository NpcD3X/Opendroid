package com.opendroid.ai.core.guard

import com.opendroid.ai.core.guard.ScreenGate.Decision
import com.opendroid.ai.core.guard.ScreenGate.WindowSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenWaitTest {

    private val allowed = Decision.Allowed("org.mozilla.firefox")
    private val away = Decision.Paused("another app is in front")

    private class Fake(val script: MutableList<Decision>) {
        var now = 0L
        var gateCalls = 0
        var paused = 0
        var resumed = 0
        var locked = false
        var stopped = false
        val wait = ScreenWait(timeoutMs = 60_000, pollMs = 500, clock = { now }, sleep = { now += it })
        fun gate(): Decision {
            gateCalls++
            return if (script.size > 1) script.removeAt(0) else script.first()
        }
        suspend fun run() = wait.await(::gate, { locked }, { stopped }, { paused++ }, { resumed++ })
    }

    @Test fun `firefox alone in front goes straight through without pausing`() = runBlocking {
        val f = Fake(mutableListOf(allowed))
        assertEquals(ScreenWait.Outcome.Allowed("org.mozilla.firefox"), f.run())
        assertEquals(0, f.paused)
    }

    @Test fun `the run pauses, then resumes when firefox is back`() = runBlocking {
        val f = Fake(mutableListOf(away, away, away, allowed))
        assertEquals(ScreenWait.Outcome.Allowed("org.mozilla.firefox"), f.run())
        assertEquals(1, f.paused)
        assertEquals(1, f.resumed)
    }

    @Test fun `after 60 seconds paused the run stops`() = runBlocking {
        val f = Fake(mutableListOf(away))
        assertEquals(ScreenWait.Outcome.Stop(ScreenWait.TIMED_OUT), f.run())
        assertTrue(f.now >= 60_000)
        assertEquals(0, f.resumed)
    }

    @Test fun `it resumes just inside the 60 seconds`() = runBlocking {
        val script = MutableList<Decision>(118) { away }.apply { add(allowed) }
        val f = Fake(script)
        assertTrue(f.run() is ScreenWait.Outcome.Allowed)
    }

    @Test fun `stop while paused ends it at once`() = runBlocking {
        val f = Fake(mutableListOf(away))
        val outcome = ScreenWait(60_000, 500, { f.now }, { f.now += it; f.stopped = true })
            .await(f::gate, { false }, { f.stopped }, {}, {})
        assertEquals(ScreenWait.Outcome.Stop(ScreenWait.STOPPED), outcome)
    }

    @Test fun `a locked phone stops the run instead of pausing it`() = runBlocking {
        val f = Fake(mutableListOf(away)).also { it.locked = true }
        assertEquals(ScreenWait.Outcome.Stop(ScreenWait.LOCKED), f.run())
        assertEquals(0, f.paused)
    }

    @Test fun `a lock during a pause stops the run`() = runBlocking {
        val f = Fake(mutableListOf(away))
        val outcome = ScreenWait(60_000, 500, { f.now }, { f.now += it; f.locked = true })
            .await(f::gate, { f.locked }, { false }, { f.paused++ }, {})
        assertEquals(ScreenWait.Outcome.Stop(ScreenWait.LOCKED), outcome)
        assertEquals(1, f.paused)
    }

    // ---- every kind of thing in front of Firefox pauses (ScreenGate decides, ScreenWait waits) ----

    private val firefox = WindowSnapshot(ScreenGate.TYPE_APPLICATION, "org.mozilla.firefox", isActive = true, isFocused = true)

    private fun pausesFor(vararg windows: WindowSnapshot): Boolean = runBlocking {
        val decision = ScreenGate.evaluate(windows.toList())
        val f = Fake(mutableListOf(decision))
        f.run()
        f.paused == 1
    }

    @Test fun `another app, the shade, an overlay, split screen and a call each pause the run`() {
        val other = firefox.copy(packageName = "com.whatsapp")
        val shade = WindowSnapshot(ScreenGate.TYPE_SYSTEM, null, isActive = true, isFocused = true)
        val overlay = WindowSnapshot(ScreenGate.TYPE_ACCESSIBILITY_OVERLAY, null, isActive = false, isFocused = false)
        val divider = WindowSnapshot(ScreenGate.TYPE_SPLIT_SCREEN_DIVIDER, null, isActive = false, isFocused = false)
        val secondApp = WindowSnapshot(ScreenGate.TYPE_APPLICATION, "com.google.android.dialer", isActive = false, isFocused = false)
        val call = other.copy(packageName = "com.android.incallui")
        assertTrue("other app", pausesFor(other))
        assertTrue("shade", pausesFor(firefox.copy(isActive = false, isFocused = false), shade))
        assertTrue("overlay", pausesFor(firefox, overlay))
        assertTrue("split screen divider", pausesFor(firefox, divider))
        assertTrue("split screen second app", pausesFor(firefox, secondApp))
        assertTrue("call screen", pausesFor(call))
        assertTrue("no windows (lock screen, nothing readable)", pausesFor())
    }

    @Test fun `OpenDroid itself in front pauses, so the agent never reads its own screen`() {
        assertTrue(pausesFor(firefox.copy(packageName = "com.npcd3x.opendroid")))
    }
}
