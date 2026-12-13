package com.opendroid.ai.core.security

import com.opendroid.ai.core.guard.CoreActions
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source tripwires that every task entry point asks the fingerprint gate, that plan
 * approval gates before claiming the proposal, and that GATED_ACTIONS can never run
 * without it.
 */
class FingerprintEntryPointGuardTest {

    private val moduleDir: File = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
    private val ai = File(moduleDir, "src/main/java/com/opendroid/ai")

    private fun code(f: File) = f.readLines()
        .filterNot { it.trim().startsWith("*") || it.trim().startsWith("//") || it.trim().startsWith("/*") }
        .joinToString("\n")

    private val loop = code(File(ai, "core/agent/AgentLoop.kt"))

    @Test fun `every task entry point calls the gate`() {
        assertTrue(loop.contains("if (!requireGate(\"Start a new task\", sessionId))"))
        assertTrue(loop.contains("if (!requireGate(reason, sessionId))"))
        assertTrue(loop.contains("if (!requireGate(\"Approve this plan\", sessionId))"))
        assertTrue(loop.contains("\"Retry this task\""))
        assertTrue(loop.contains("\"Resume this plan\""))
    }

    @Test fun `a new ASK_USER answer is not gated but a new task is`() {
        assertTrue(loop.contains("if (!isAnsweringPendingQuestion)"))
        assertTrue(loop.contains("requireGate(\"Start a new task\""))
    }

    @Test fun `plan approval gates before the proposal is claimed`() {
        val gateAt = loop.indexOf("requireGate(\"Approve this plan\"")
        val claimAt = loop.indexOf("if (!claimProposedPlan(_agentState, planId)) return@launch")
        assertTrue("gate missing", gateAt >= 0)
        assertTrue("claim missing", claimAt >= 0)
        assertTrue("claim ran before the gate", gateAt < claimAt)
    }

    @Test fun `GATED_ACTIONS is enforced before dispatch`() {
        assertTrue(code(File(ai, "core/guard/CoreActions.kt")).contains("val GATED_ACTIONS"))
        val gatedAt = loop.indexOf("val gatedRefusal = biometricGate.refusalForGatedAction(")
        val dispatchAt = loop.indexOf("actionSequenceExecutor.dispatch(stepToExecute.action")
        assertTrue("gated check missing", gatedAt >= 0)
        assertTrue("dispatch missing", dispatchAt >= 0)
        assertTrue("gated check ran after dispatch", gatedAt < dispatchAt)
    }

    @Test fun `settings, key changes and connection tests call the gate`() {
        val settings = code(File(ai, "ui/viewmodel/SettingsViewModel.kt"))

        assertTrue(settings.contains("authorizeSettingsEntry("))
        assertTrue(settings.contains("authorized(\"Change the saved API key\")"))
        assertTrue(settings.contains("authorized(\"Clear the saved provider key\")"))
        assertEquals(
            2,
            Regex("authorized\\(\"Test the connection\"\\)").findAll(settings).count()
        )
        // Both ways into the Settings tab go through the ViewModel gate.
        assertEquals(
            2,
            Regex("authorizeSettingsEntry\\(").findAll(code(File(ai, "ui/Navigation.kt"))).count()
        )
    }

    @Test fun `the gated set is empty today and holds only core handlers`() {
        val core = code(File(ai, "core/guard/CoreActions.kt"))
        assertTrue(core.contains("val GATED_ACTIONS: Set<String> = emptySet()"))
        assertEquals(emptySet<String>(), CoreActions.GATED_ACTIONS)
        assertTrue(CoreActions.HANDLERS.containsAll(CoreActions.GATED_ACTIONS))
    }
}
