package com.opendroid.ai.core.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Source scans that keep the screen-reading and typing design from drifting. Like
 * RemovedCapabilityGuardTest they read the main sources as text, comments included.
 */
class PhoneSafetySourceGuardTest {
    private val moduleDir: File = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
    private val mainDir = File(moduleDir, "src/main")
    private val ai = File(mainDir, "java/com/opendroid/ai")
    /** Source text without comment lines, so a sentence in a doc comment never counts as code. */
    private fun code(f: File) = f.readLines()
        .filterNot { it.trim().startsWith("*") || it.trim().startsWith("//") || it.trim().startsWith("/*") }
        .joinToString("\n")

    private val service = code(File(ai, "accessibility/OpenDroidAccessibilityService.kt"))

    private fun mainKotlin() = mainDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test fun `the screen is reached through one guarded function only`() {
        assertEquals(1, Regex("rootInActiveWindow").findAll(service).count())
        assertTrue(service.contains("private fun guardedRoot()"))
        // No other class reads a window root.
        val others = mainKotlin().filter { it.name != "OpenDroidAccessibilityService.kt" }
            .filter { Regex("rootInActiveWindow|\\.windows\\b|getWindows\\(").containsMatchIn(code(it)) }
        assertEquals(emptyList<File>(), others)
    }

    @Test fun `only an ordinary app window is opened to read its package, never the keyboard`() {
        assertTrue(service.contains("if (w.type == ScreenGate.TYPE_APPLICATION)"))
        assertEquals(1, Regex("\\bw\\.root\\b").findAll(service).count())
    }

    @Test fun `no screenshot API is called anywhere`() {
        val hits = mainKotlin().filter {
            Regex("\\btakeScreenshot\\s*\\(|takeScreenshotOfWindow|TakeScreenshotCallback|MediaProjection").containsMatchIn(it.readText())
        }
        assertEquals(emptyList<File>(), hits)
        assertTrue(service.contains("suspend fun takeScreenshotAndEncode(): String? = null"))
    }

    @Test fun `typing sets the field text directly and never opens the keyboard or the clipboard`() {
        val typingFiles = listOf(
            File(ai, "accessibility/OpenDroidAccessibilityService.kt"),
            File(ai, "accessibility/AccessibilityNodeTraversal.kt"),
            File(ai, "accessibility/GenericAppAutomator.kt")
        )
        val forbidden = Regex(
            "ACTION_PASTE|ACTION_COPY|ACTION_CUT|ClipboardManager|ClipData|InputMethodManager|showSoftInput|" +
                "SHOW_IME|ACTION_SHOW_ON_SCREEN|dispatchGesture|GestureDescription|InputConnection"
        )
        typingFiles.forEach { f ->
            val m = forbidden.find(f.readText())
            if (m != null) fail("${f.name} uses ${m.value}")
        }
        assertTrue(File(ai, "accessibility/AccessibilityNodeTraversal.kt").readText().contains("ACTION_SET_TEXT"))
        assertTrue(service.contains("ACTION_SET_TEXT"))
    }

    @Test fun `the typing action has no fallback path`() {
        val advanced = File(ai, "actions/AdvancedControlActions.kt").readText()
        val body = advanced.substringAfter("private class TypeTextAction").substringBefore("private class ScrollAction")
        assertTrue(!Regex("(?i)clipboard|paste|keyboard|ime").containsMatchIn(body.replace("TYPE_TEXT", "")))
    }

    @Test fun `the accessibility service only listens to the allowed app`() {
        val config = File(mainDir, "res/xml/accessibility_service_config.xml").readText()
        val pkgs = Regex("android:packageNames=\"([^\"]*)\"").find(config)?.groupValues?.get(1)
            ?.split(",")?.map { it.trim() }?.toSet()
        assertEquals(AppPolicy.ALLOW_LIST, pkgs)
    }

    @Test fun `no click-by-coordinates and no gesture dispatch remain`() {
        val hits = mainKotlin().filter { Regex("dispatchGesture|clickCoordinates|ClickCoordinatesAction").containsMatchIn(it.readText()) }
        assertEquals(emptyList<File>(), hits)
    }

    @Test fun `open app can only reach allow-listed packages`() {
        val system = File(ai, "actions/SystemActions.kt").readText()
        val open = system.substringAfter("private class OpenAppAction").substringBefore("private class AskUserAction")
        assertTrue(open.contains("AppPolicy.isAllowed"))
        assertTrue(!open.contains("getInstalledApplications"))
    }

    @Test fun `only the guard writes the action log and no action handler touches it`() {
        val users = mainKotlin().filter { it.readText().contains("ActionLogStore") }.map { it.name }.sorted()
        assertEquals(
            listOf("ActionGuard.kt", "ActionLogScreen.kt".takeIf { false }, "ActionLogStore.kt", "ActionLogViewModel.kt").filterNotNull().sorted(),
            users
        )
        assertTrue(!Regex("\\.delete\\(|clear|remove").containsMatchIn(File(ai, "ui/screens/ActionLogScreen.kt").readText().replace("removed automatically", "")))
    }

    @Test fun `the dispatcher registers only guarded core handlers`() {
        val d = File(ai, "actions/ActionDispatcher.kt").readText()
        assertTrue(d.contains("it.name in CoreActions.HANDLERS"))
        assertTrue(d.contains("GuardedAction(it, actionGuard)"))
    }

    @Test fun `every step is checked against the approved plan before it runs, and there is one dispatch`() {
        val loop = File(ai, "core/agent/AgentLoop.kt").readText()
        val verifyAt = loop.indexOf("approvals.verify(planManager.currentPlan.value)")
        val dispatches = Regex("actionSequenceExecutor\\.dispatch\\(").findAll(loop).toList()
        // A typed per-step question no longer exists: the fingerprint on the plan is the approval.
        assertTrue(!loop.contains("confirmEveryAction"))
        assertTrue(verifyAt >= 0)
        // Exactly one place runs a step (no fallback dispatch), and it comes after the check.
        assertEquals(1, dispatches.size)
        assertTrue(verifyAt < dispatches.single().range.first)
    }
}
