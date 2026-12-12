package com.opendroid.ai.core.guard

import com.opendroid.ai.core.guard.ScreenGate.Decision
import com.opendroid.ai.core.guard.ScreenGate.WindowSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The blind-outside-allowed-apps rule, decided from package names and window flags only. */
class ScreenGateTest {

    private val firefox = WindowSnapshot(ScreenGate.TYPE_APPLICATION, "org.mozilla.firefox", isActive = true, isFocused = true)

    private fun paused(vararg w: WindowSnapshot) = ScreenGate.evaluate(w.toList()) is Decision.Paused

    @Test fun `Firefox alone in front is allowed`() {
        assertEquals(Decision.Allowed("org.mozilla.firefox"), ScreenGate.evaluate(listOf(firefox)))
    }

    @Test fun `no windows pauses`() {
        assertTrue(ScreenGate.evaluate(emptyList()) is Decision.Paused)
    }

    @Test fun `no active window pauses`() {
        assertTrue(paused(firefox.copy(isActive = false, isFocused = false)))
    }

    @Test fun `two active windows pause`() {
        assertTrue(paused(firefox, firefox.copy(packageName = "org.mozilla.firefox")))
    }

    @Test fun `any other app in front pauses`() {
        listOf(
            "com.android.settings", "com.whatsapp", "com.opendroid.aiagent", "com.npcd3x.opendroid",
            "com.example.random", null
        )
            .forEach { assertTrue(it.toString(), paused(firefox.copy(packageName = it))) }
    }

    @Test fun `a never-list app in front pauses`() {
        AppPolicy.NEVER_LIST.forEach { assertTrue(it, paused(firefox.copy(packageName = it))) }
    }

    @Test fun `the notification shade in front pauses`() {
        val shade = WindowSnapshot(ScreenGate.TYPE_SYSTEM, null, isActive = true, isFocused = true)
        assertTrue(paused(shade, firefox.copy(isActive = false, isFocused = false)))
    }

    @Test fun `a focused system window over Firefox pauses`() {
        val dialog = WindowSnapshot(ScreenGate.TYPE_SYSTEM, null, isActive = false, isFocused = true)
        assertTrue(paused(firefox, dialog))
    }

    @Test fun `an unfocused system bar next to Firefox is fine`() {
        val bar = WindowSnapshot(ScreenGate.TYPE_SYSTEM, null, isActive = false, isFocused = false)
        assertTrue(ScreenGate.evaluate(listOf(firefox, bar)) is Decision.Allowed)
    }

    @Test fun `overlays and split screen pause`() {
        listOf(ScreenGate.TYPE_ACCESSIBILITY_OVERLAY, ScreenGate.TYPE_MAGNIFICATION_OVERLAY, ScreenGate.TYPE_SPLIT_SCREEN_DIVIDER)
            .forEach { type ->
                assertTrue("type $type", paused(firefox, WindowSnapshot(type, null, isActive = false, isFocused = false)))
            }
    }

    @Test fun `a second app window beside Firefox pauses`() {
        val other = WindowSnapshot(ScreenGate.TYPE_APPLICATION, "com.whatsapp", isActive = false, isFocused = false)
        assertTrue(paused(firefox, other))
    }

    @Test fun `a keyboard window does not pause and carries no package, so it is never read`() {
        val keyboard = WindowSnapshot(ScreenGate.TYPE_INPUT_METHOD, null, isActive = false, isFocused = false)
        assertEquals(Decision.Allowed("org.mozilla.firefox"), ScreenGate.evaluate(listOf(firefox, keyboard)))
    }

    @Test fun `pause reasons never contain a package name or screen content`() {
        val d = ScreenGate.evaluate(listOf(firefox.copy(packageName = "com.whatsapp"))) as Decision.Paused
        assertTrue(!d.reason.contains("whatsapp"))
    }
}
