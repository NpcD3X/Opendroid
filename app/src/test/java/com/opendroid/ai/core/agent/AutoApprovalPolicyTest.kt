package com.opendroid.ai.core.agent

import com.opendroid.ai.data.models.AutoMode
import com.opendroid.ai.data.models.Plan
import com.opendroid.ai.data.models.PlanStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoApprovalPolicyTest {

    private fun step(id: String, action: String, fallback: String = "") = PlanStep(
        stepId = id,
        order = id.substring(1).toInt(),
        description = "step $id",
        action = action,
        params = emptyMap(),
        fallback = fallback
    )

    private fun plan(vararg actions: String) = Plan(
        planId = "p1",
        goal = "test goal",
        estimatedDuration = "1m",
        estimatedSteps = actions.size,
        steps = actions.mapIndexed { i, a -> step("s$i", a) }
    )

    private val granted = setOf("SCROLL", "GET_SCREEN_TEXT", "WAIT")

    @Test
    fun `OFF never auto-approves`() {
        assertFalse(AutoApprovalPolicy.shouldAutoApprove(AutoMode.OFF, granted, plan("SCROLL")))
    }

    @Test
    fun `AUTO approves when every step is granted`() {
        assertTrue(AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, granted, plan("SCROLL", "GET_SCREEN_TEXT")))
    }

    @Test
    fun `AUTO is all-or-nothing - one ungranted step blocks the whole plan`() {
        assertFalse(AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, granted, plan("SCROLL", "TYPE_TEXT")))
    }

    @Test
    fun `YOLO approves safe actions without an allowlist grant`() {
        assertTrue(AutoApprovalPolicy.shouldAutoApprove(AutoMode.YOLO, emptySet(), plan("SCROLL")))
    }

    @Test
    fun `AUTO blocks when primary is granted but fallback is not`() {
        val steps = listOf(step("s0", "SCROLL", fallback = "TYPE_TEXT"))
        val p = Plan("p1", "test", "1m", 1, steps)
        assertFalse(AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, granted, p))
        assertEquals(listOf("TYPE_TEXT"), AutoApprovalPolicy.blockedActions(granted, steps))
    }

    @Test
    fun `AUTO approves when primary and fallback are both granted`() {
        val steps = listOf(step("s0", "SCROLL", fallback = "GET_SCREEN_TEXT"))
        assertTrue(
            AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, granted, Plan("p1", "test", "1m", 1, steps))
        )
    }

    @Test
    fun `blank fallback is ignored`() {
        val steps = listOf(step("s0", "SCROLL", fallback = "   "))
        assertTrue(
            AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, granted, Plan("p1", "test", "1m", 1, steps))
        )
    }

    @Test
    fun `AUTO proposes a conditional send that runs before anything checks the condition`() {
        val smsGranted = granted + "TYPE_TEXT"
        val conditional = "If it rains tomorrow, text my wife that I'll pick up the kids"
        assertFalse(AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, smsGranted, plan("TYPE_TEXT"), conditional))
        assertFalse(
            AutoApprovalPolicy.shouldAutoApprove(
                AutoMode.AUTO, smsGranted, plan("TYPE_TEXT", "GET_SCREEN_TEXT"), "Text my wife I'll pick up the kids if it rains"
            )
        )
    }

    @Test
    fun `AUTO still runs a conditional send once a data step checks the condition first`() {
        val smsGranted = granted + "TYPE_TEXT"
        val conditional = "If it rains tomorrow, text my wife that I'll pick up the kids"
        assertTrue(
            AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, smsGranted, plan("GET_SCREEN_TEXT", "TYPE_TEXT"), conditional)
        )
    }

    @Test
    fun `AUTO still runs an unconditional granted send`() {
        assertTrue(
            AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, granted + "TYPE_TEXT", plan("TYPE_TEXT"), "text my wife hi")
        )
    }

    @Test
    fun `YOLO keeps approving a conditional send`() {
        assertTrue(
            AutoApprovalPolicy.shouldAutoApprove(AutoMode.YOLO, emptySet(), plan("TYPE_TEXT"), "if it rains text my wife")
        )
    }

    @Test
    fun `blank primary action is ignored`() {
        val steps = listOf(step("s0", "   "))
        assertTrue(
            AutoApprovalPolicy.shouldAutoApprove(AutoMode.AUTO, emptySet(), Plan("p1", "test", "1m", 1, steps))
        )
        assertEquals(emptyList<String>(), AutoApprovalPolicy.blockedActions(emptySet(), steps))
    }
}
