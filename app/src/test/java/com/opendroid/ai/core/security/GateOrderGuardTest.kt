package com.opendroid.ai.core.security

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source tripwires for the order of things around the fingerprint gate in AgentLoop. AgentLoop
 * cannot be built on the JVM (too many Android parts), so the order is pinned in the source and
 * the pieces it uses (SingleFlight, runAfterGate, confirmationQuestion) are tested directly.
 */
class GateOrderGuardTest {

    private val moduleDir: File = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
    private val ai = File(moduleDir, "src/main/java/com/opendroid/ai")

    private fun code(f: File) = f.readLines()
        .filterNot { it.trim().startsWith("*") || it.trim().startsWith("//") || it.trim().startsWith("/*") }
        .joinToString("\n")

    private val loop = code(File(ai, "core/agent/AgentLoop.kt"))

    private fun section(from: String, to: String): String {
        val start = loop.indexOf(from)
        assertTrue("missing $from", start >= 0)
        val end = loop.indexOf(to, start)
        assertTrue("missing $to", end > start)
        return loop.substring(start, end)
    }

    @Test fun `a running task is not cancelled before the new task passes the gate`() {
        val submit = section("private fun submitQuery(", "private fun launchRetry(")
        val gateAt = submit.indexOf("requireGate(\"Start a new task\"")
        val cancelAt = submit.indexOf("replacedJob?.cancel()")
        val abandonAt = submit.indexOf("abandonWaitingTask(it)")
        assertTrue(gateAt >= 0 && cancelAt > gateAt && abandonAt > gateAt)
        // Nothing before the gate cancels or abandons the running task.
        val beforeGate = submit.substring(0, gateAt)
        assertTrue(!beforeGate.contains("currentJob?.cancel()"))
        assertTrue(!beforeGate.contains("abandonWaitingTask("))
        assertTrue(!beforeGate.contains("replacedJob?.cancel()"))
    }

    @Test fun `retry and resume cancel the old task only after the gate`() {
        val retry = section("private fun launchRetry(", "private suspend fun processQueryLocked(")
        val gateAt = retry.indexOf("if (!requireGate(reason, sessionId)) return@launch")
        val cancelAt = retry.indexOf("replacedJob?.cancel()")
        assertTrue(gateAt >= 0 && cancelAt > gateAt)
        assertTrue(!retry.substring(0, gateAt).contains("currentJob?.cancel()"))
        assertTrue(!retry.substring(0, gateAt).contains("abandonWaitingTask("))
    }

    @Test fun `plan approval takes the single-flight slot, gates, claims, then cancels the old task`() {
        val approve = section("override fun approveProposedPlan(", "private suspend fun runApproved(")
        val slotAt = approve.indexOf("approveFlight.tryStart() ?: return")
        val gateAt = approve.indexOf("requireGate(\"Approve this plan\"")
        val claimAt = approve.indexOf("claimProposedPlan(_agentState, planId)")
        val cancelAt = approve.indexOf("replacedJob?.cancel()")
        assertTrue(slotAt in 0 until gateAt)
        assertTrue(gateAt < claimAt && claimAt < cancelAt)
        assertTrue(!approve.contains("currentJob?.cancel()"))
        // The slot is freed after the gate and when the job ends.
        assertTrue(approve.contains("release()"))
        assertTrue(approve.contains("invokeOnCompletion"))
    }

    @Test fun `the typed message is saved to the chat before the gate`() {
        val submit = section("private fun submitQuery(", "private fun launchRetry(")
        val saveAt = submit.indexOf("conversationRepository.insertMessage(sessionId, userMsg)")
        val gateAt = submit.indexOf("requireGate(\"Start a new task\"")
        assertTrue(saveAt in 0 until gateAt)
    }

    @Test fun `a denial does not reset the state of a task that is still running`() {
        val gate = section("private suspend fun requireGate(", "private suspend fun confirmEveryAction(")
        assertTrue(gate.contains("!other.isActive"))
    }

    @Test fun `the confirmation card is built by confirmationQuestion and never cuts text silently`() {
        assertTrue(loop.contains("confirmationQuestion(step.description, canonical, params)"))
        assertTrue(!loop.contains(".take(60)"))
    }
}
