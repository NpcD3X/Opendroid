package com.opendroid.ai.core.agent

import com.opendroid.ai.data.models.Plan
import com.opendroid.ai.data.models.PlanStep
import com.opendroid.ai.data.models.StepStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanApprovalTest {

    private fun step(id: String, order: Int, action: String, params: Map<String, String> = emptyMap()) =
        PlanStep(stepId = id, order = order, description = "d$order", action = action, params = params)

    private fun plan(vararg steps: PlanStep) =
        Plan(planId = "p1", goal = "g", estimatedDuration = "", estimatedSteps = steps.size, steps = steps.toList())

    private val base = plan(
        step("s1", 1, "OPEN_APP", mapOf("appName" to "Firefox")),
        step("s2", 2, "TYPE_TEXT", mapOf("searchText" to "Search", "content" to "cats"))
    )

    private class Clock(var now: Long = 1_000L) : () -> Long {
        override fun invoke() = now
    }

    // ---- the hash ----

    @Test fun `the same steps give the same hash and any change gives another`() {
        val h = PlanHash.plan(base.steps)
        assertEquals(h, PlanHash.plan(base.steps.reversed()))
        val edited = base.steps.map { if (it.stepId == "s2") it.copy(params = it.params + ("content" to "dogs")) else it }
        assertNotEquals(h, PlanHash.plan(edited))
        assertNotEquals(h, PlanHash.plan(base.steps.map { it.copy(action = "SCROLL") }))
        assertNotEquals(h, PlanHash.plan(base.steps.map { it.copy(fallback = "CLICK_TEXT") }))
        assertNotEquals(h, PlanHash.plan(base.steps.take(1)))
    }

    @Test fun `a reordered plan has another hash`() {
        val swapped = listOf(base.steps[0].copy(order = 2), base.steps[1].copy(order = 1))
        assertNotEquals(PlanHash.plan(base.steps), PlanHash.plan(swapped))
    }

    @Test fun `values cannot imitate a field boundary`() {
        val a = listOf(step("s1", 1, "TYPE_TEXT", mapOf("a" to "b:1:c")))
        val b = listOf(step("s1", 1, "TYPE_TEXT", mapOf("a" to "b", "1" to "c")))
        assertNotEquals(PlanHash.plan(a), PlanHash.plan(b))
    }

    @Test fun `run state is not part of the hash`() {
        val ran = base.steps.map { it.copy(status = StepStatus.COMPLETED, result = "x") }
        assertEquals(PlanHash.step(base.steps[0]), PlanHash.step(ran[0]))
    }

    // ---- the ledger ----

    @Test fun `nothing is approved until the hash is stored`() {
        val ledger = ApprovalLedger(Clock())
        assertNull(ledger.hashFor("p1"))
        assertEquals(ApprovalLedger.Start.NotApproved, ledger.begin("p1"))
        assertEquals(ApprovalLedger.Verdict.NoApproval, ledger.verify(base))
        ledger.record(base)
        assertEquals(PlanHash.plan(base.steps), ledger.hashFor("p1"))
        assertEquals(ApprovalLedger.Start.Ok, ledger.begin("p1"))
        assertEquals(ApprovalLedger.Verdict.Ok, ledger.verify(base))
    }

    @Test fun `an approval for another plan does not start this one`() {
        val ledger = ApprovalLedger(Clock())
        ledger.record(base)
        assertEquals(ApprovalLedger.Start.NotApproved, ledger.begin("p2"))
        assertTrue(ledger.verify(base.copy(planId = "p2")) is ApprovalLedger.Verdict.Changed)
    }

    @Test fun `an unused approval expires after ten minutes`() {
        val clock = Clock()
        val ledger = ApprovalLedger(clock)
        ledger.record(base)
        clock.now += ApprovalLedger.EXPIRY_MS + 1
        assertEquals(ApprovalLedger.Start.Expired, ledger.begin("p1"))
        // And it is gone: it cannot be used on a second try.
        assertEquals(ApprovalLedger.Start.NotApproved, ledger.begin("p1"))
    }

    @Test fun `an approval used just inside ten minutes still starts`() {
        val clock = Clock()
        val ledger = ApprovalLedger(clock)
        ledger.record(base)
        clock.now += ApprovalLedger.EXPIRY_MS
        assertEquals(ApprovalLedger.Start.Ok, ledger.begin("p1"))
    }

    @Test fun `a run that started keeps going past ten minutes, a second run does not`() {
        val clock = Clock()
        val ledger = ApprovalLedger(clock)
        ledger.record(base)
        ledger.begin("p1")
        clock.now += ApprovalLedger.EXPIRY_MS * 3
        assertEquals(ApprovalLedger.Start.Ok, ledger.begin("p1")) // a resume of the same run
        ledger.clear()
        assertEquals(ApprovalLedger.Start.NotApproved, ledger.begin("p1"))
    }

    @Test fun `approving again replaces the old approval`() {
        val clock = Clock()
        val ledger = ApprovalLedger(clock)
        ledger.record(base)
        val edited = base.copy(steps = base.steps.map { it.copy(description = "other") })
        ledger.record(edited)
        assertEquals(ApprovalLedger.Verdict.Ok, ledger.verify(edited))
        assertTrue(ledger.verify(base) is ApprovalLedger.Verdict.Changed)
    }

    // ---- verification before each step ----

    @Test fun `a Plan-tab edit of a pending step is a mismatch`() {
        val ledger = ApprovalLedger(Clock()).apply { record(base) }
        val edited = base.copy(steps = base.steps.map {
            if (it.stepId == "s2") it.copy(params = mapOf("searchText" to "Search", "content" to "something else")) else it
        })
        assertTrue(ledger.verify(edited) is ApprovalLedger.Verdict.Changed)
    }

    @Test fun `a description edit is a mismatch too`() {
        val ledger = ApprovalLedger(Clock()).apply { record(base) }
        assertTrue(ledger.verify(base.copy(steps = base.steps.map { it.copy(description = "new") })) is ApprovalLedger.Verdict.Changed)
    }

    @Test fun `reordering, adding and removing steps are mismatches`() {
        val ledger = ApprovalLedger(Clock()).apply { record(base) }
        val swapped = base.copy(steps = listOf(base.steps[0].copy(order = 2), base.steps[1].copy(order = 1)))
        assertTrue(ledger.verify(swapped) is ApprovalLedger.Verdict.Changed)
        assertTrue(ledger.verify(base.copy(steps = base.steps + step("s3", 3, "SCROLL"))) is ApprovalLedger.Verdict.Changed)
        assertTrue(ledger.verify(base.copy(steps = base.steps.take(1))) is ApprovalLedger.Verdict.Changed)
    }

    @Test fun `a step that already ran may carry its run state and forgotten secret`() {
        val ledger = ApprovalLedger(Clock()).apply { record(base) }
        val running = base.copy(steps = listOf(
            base.steps[0].copy(status = StepStatus.COMPLETED, result = "Firefox is open!"),
            // The finished step's typed text may be wiped from the stored plan; its place and action stay.
            base.steps[1].copy(status = StepStatus.COMPLETED, params = mapOf("searchText" to "Search"))
        ))
        assertEquals(ApprovalLedger.Verdict.Ok, ledger.verify(running))
        // A finished step turned into another action is still a mismatch.
        assertTrue(ledger.verify(running.copy(steps = running.steps.map { it.copy(action = "SCROLL") })) is ApprovalLedger.Verdict.Changed)
    }

    @Test fun `a step that is running is compared in full`() {
        val ledger = ApprovalLedger(Clock()).apply { record(base) }
        val ok = base.copy(steps = base.steps.map { if (it.stepId == "s1") it.copy(status = StepStatus.RUNNING) else it })
        assertEquals(ApprovalLedger.Verdict.Ok, ledger.verify(ok))
        val bad = ok.copy(steps = ok.steps.map { if (it.stepId == "s1") it.copy(params = mapOf("appName" to "Settings")) else it })
        assertTrue(ledger.verify(bad) is ApprovalLedger.Verdict.Changed)
    }

    @Test fun `no live plan is a mismatch`() {
        val ledger = ApprovalLedger(Clock()).apply { record(base) }
        assertTrue(ledger.verify(null) is ApprovalLedger.Verdict.Changed)
    }

    @Test fun `clearing ends the approval so the next run needs a new one`() {
        val ledger = ApprovalLedger(Clock()).apply { record(base) }
        ledger.clear()
        assertEquals(ApprovalLedger.Verdict.NoApproval, ledger.verify(base))
    }

    // ---- hand-off steps ----

    @Test fun `ASK_USER and CHAT end the plan, nothing else does`() {
        assertTrue(endsPlanWithMessage("ASK_USER"))
        assertTrue(endsPlanWithMessage("DISPLAY_INFO"))
        listOf("OPEN_APP", "TYPE_TEXT", "WAIT", "GET_SCREEN_TEXT", "SEARCH").forEach { assertFalse(endsPlanWithMessage(it)) }
        assertEquals("hi", handOffMessage(mapOf("response" to "hi")))
        assertEquals("q?", handOffMessage(mapOf("question" to "q?", "response" to "r")))
    }

    // ---- a typed yes or no approves and declines nothing ----

    private val main = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
        .let { File(it, "src/main/java/com/opendroid/ai") }

    @Test fun `no code reads a typed yes or no as an approval`() {
        assertFalse(File(main, "actions/ConfirmationReply.kt").exists())
        val offenders = main.walkTopDown().filter { it.extension == "kt" }.filter { f ->
            // comments may still mention the old names; only code counts
            val t = f.readLines().filterNot { it.trim().startsWith("//") || it.trim().startsWith("*") || it.trim().startsWith("/*") }
                .joinToString("\n")
            t.contains("ConfirmationReply") || t.contains("askForConfirmation") ||
                t.contains("confirmEveryAction") || t.contains("awaitUserResponse(") ||
                t.contains("Reply yes or no")
        }.map { it.name }.toList()
        assertEquals(emptyList<String>(), offenders)
    }

    @Test fun `the only approval path is the fingerprint on the plan`() {
        val loop = File(main, "core/agent/AgentLoop.kt").readText()
        // approveProposedPlan is the one place that records an approval, and it follows the gate.
        assertEquals(1, Regex("approvals\\.record\\(").findAll(loop).count())
        val ask = File(main, "actions/SystemActions.kt").readText()
        assertFalse(ask.contains("await"))
    }
}
