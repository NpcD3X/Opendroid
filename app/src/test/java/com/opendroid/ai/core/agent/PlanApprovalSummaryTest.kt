package com.opendroid.ai.core.agent

import com.opendroid.ai.data.models.Plan
import com.opendroid.ai.data.models.PlanStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The approval card lists every step in full, built from the steps themselves rather than the
 * goal and step count the model wrote about its own plan.
 */
class PlanApprovalSummaryTest {

    private fun step(id: String, order: Int, action: String, params: Map<String, String> = emptyMap()) = PlanStep(
        stepId = id,
        order = order,
        description = "Check the forecast",
        action = action,
        params = params,
        fallback = ""
    )

    private fun plan(vararg steps: PlanStep) = Plan(
        planId = "p1",
        goal = "A goal the model wrote",
        estimatedDuration = "",
        estimatedSteps = 1,
        steps = steps.toList()
    )

    @Test fun `the step count comes from the steps, not the model's estimate`() {
        val p = plan(step("s1", 1, "WAIT"), step("s2", 2, "OPEN_APP"), step("s3", 3, "SCROLL"))
        assertEquals(3, PlanApprovalSummary.stepLines(p).size)
        assertEquals("3 steps", PlanApprovalSummary.stepCount(p))
        assertEquals("1 step", PlanApprovalSummary.stepCount(plan(step("s1", 1, "WAIT"))))
    }

    @Test fun `every step shows its action and every value in full`() {
        val p = plan(
            step("s1", 1, "OPEN_APP", mapOf("appName" to "Firefox")),
            step("s2", 2, "TYPE_TEXT", mapOf("searchText" to "Search", "content" to "weather in Oslo tomorrow")),
            step("s3", 3, "AGENT_FOLDER_CREATE", mapOf("filename" to "n.txt", "content" to "line one\nline two"))
        )
        val lines = PlanApprovalSummary.stepLines(p)
        assertEquals("OPEN_APP (appName: \"Firefox\")", lines[0])
        assertEquals("TYPE_TEXT (searchText: \"Search\", content: \"weather in Oslo tomorrow\")", lines[1])
        assertEquals("AGENT_FOLDER_CREATE (filename: \"n.txt\", content: \"line one\u23CEline two\")", lines[2])
    }

    @Test fun `a value of 500 characters is shown whole, never cut`() {
        val value = "q".repeat(500)
        val line = PlanApprovalSummary.stepLines(plan(step("s1", 1, "SEARCH", mapOf("query" to value)))).single()
        assertTrue(line.contains(value))
        assertFalse(line.contains("\u2026"))
    }

    @Test fun `hidden characters show as markers`() {
        val line = PlanApprovalSummary.stepLines(
            plan(step("s1", 1, "TYPE_TEXT", mapOf("content" to "send \u202Egpj.exe")))
        ).single()
        assertTrue(line.contains("send [U+202E]gpj.exe"))
        assertFalse(line.any { isInvisibleFormatChar(it) })
    }

    @Test fun `the spoken prompt tells the user to use the fingerprint, not to say yes`() {
        val spoken = PlanApprovalSummary.spokenPrompt(plan(step("s1", 1, "WAIT")))
        assertTrue(spoken.contains("fingerprint"))
        assertFalse(spoken.contains("yes", ignoreCase = true))
    }
}
