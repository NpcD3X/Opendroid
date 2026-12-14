package com.opendroid.ai.core.agent

import com.opendroid.ai.core.llm.buildPlanningRequest
import com.opendroid.ai.core.llm.prompts.AgentPrompts
import com.opendroid.ai.data.models.ChatMessage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanRoutingTest {

    private val goodPlan = """{"goal":"g","estimatedSteps":1,"estimatedDuration":"1 minute","steps":[{"stepId":"s1","order":1,"description":"Open Firefox","action":"OPEN_APP","params":{"appName":"Firefox"}}]}"""
    private val chatPlan = """{"goal":"g","estimatedSteps":1,"estimatedDuration":"1 minute","steps":[{"stepId":"s1","order":1,"description":"reply","action":"CHAT","params":{"response":"I can't open apps."}}]}"""

    private class Script(vararg replies: String) {
        val hints = mutableListOf<String?>()
        private val queue = replies.toMutableList()
        suspend fun ask(hint: String?): String {
            hints += hint
            return queue.removeAt(0)
        }
    }

    private fun obtain(text: String, script: Script) = runBlocking {
        PlanRouting.obtain(text, script::ask) { parsePlanFromLlmResponse(it, text) }
    }

    // ---- 4.2 parse failures ----

    @Test fun `fences and trailing text around a plan are stripped, no retry needed`() {
        val s = Script("```json\n$goodPlan\n```\nHope that helps!")
        assertTrue(obtain("open firefox", s) is PlanRouting.Outcome.Planned)
        assertEquals(listOf<String?>(null), s.hints)
    }

    @Test fun `a reply that is not a plan is retried once, asking for only the JSON`() {
        val s = Script("Sure! I will open Firefox for you.", goodPlan)
        assertTrue(obtain("open firefox", s) is PlanRouting.Outcome.Planned)
        assertEquals(listOf<String?>(null, PlanRouting.JSON_ONLY_HINT), s.hints)
    }

    @Test fun `two bad replies end as unparseable after exactly two asks`() {
        val s = Script("no json here", "still {not json")
        assertEquals(PlanRouting.Outcome.Unparseable, obtain("open firefox", s))
        assertEquals(2, s.hints.size)
    }

    @Test fun `an empty plan counts as a bad reply`() {
        val s = Script("""{"goal":"g","estimatedSteps":0,"estimatedDuration":"1","steps":[]}""", goodPlan)
        assertTrue(obtain("open firefox", s) is PlanRouting.Outcome.Planned)
        assertEquals(2, s.hints.size)
    }

    @Test fun `the failure sentence is fixed and carries no model text`() {
        assertEquals("I couldn't make a plan from that. Your text is kept; try again.", PlanRouting.FAILURE_MESSAGE)
    }

    // ---- 4.1 routing ----

    @Test fun `a CHAT-only plan for a request to open or search is retried once with the stronger instruction`() {
        val s = Script(chatPlan, goodPlan)
        val out = obtain("Open Firefox and do 10 searches", s) as PlanRouting.Outcome.Planned
        assertEquals("OPEN_APP", out.plan.steps.single().action)
        assertEquals(listOf<String?>(null, PlanRouting.ROUTING_HINT), s.hints)
    }

    @Test fun `if the retry is still CHAT the first answer is shown as it is, with no third ask`() {
        val s = Script(chatPlan, chatPlan)
        val out = obtain("search for cats", s) as PlanRouting.Outcome.Planned
        assertTrue(PlanRouting.isChatOnly(out.plan))
        assertEquals(2, s.hints.size)
    }

    @Test fun `a retry that is not a plan keeps the first CHAT answer`() {
        val s = Script(chatPlan, "garbage")
        assertTrue(PlanRouting.isChatOnly((obtain("click the login", s) as PlanRouting.Outcome.Planned).plan))
    }

    @Test fun `pure conversation is not retried`() {
        val s = Script(chatPlan)
        assertTrue(obtain("hello, how are you?", s) is PlanRouting.Outcome.Planned)
        assertEquals(1, s.hints.size)
    }

    @Test fun `device-action words are recognised`() {
        listOf("open Firefox", "Search for dogs", "please type hello", "read the page", "save this note", "scroll down", "look up pasta")
            .forEach { assertTrue(it, PlanRouting.asksForDeviceAction(it)) }
        listOf("hello", "what is a prime number", "thanks").forEach { assertFalse(it, PlanRouting.asksForDeviceAction(it)) }
    }

    // ---- the request and prompt ----

    @Test fun `a retry adds one fixed sentence as a second user turn and nothing from the model`() {
        val user = ChatMessage("1", "do ten searches", ChatMessage.Sender.USER)
        val plain = buildPlanningRequest(user)
        val retry = buildPlanningRequest(user, PlanRouting.ROUTING_HINT)
        assertEquals(listOf("do ten searches"), plain.messages.map { it.text })
        assertEquals(listOf("do ten searches", PlanRouting.ROUTING_HINT), retry.messages.map { it.text })
        assertEquals(AgentPrompts.PLANNER_SYSTEM_PROMPT, retry.systemPrompt)
        assertTrue(retry.messages.all { it.sender == ChatMessage.Sender.USER })
    }

    @Test fun `the planner is told it can do the actions and must never say it cannot`() {
        val p = AgentPrompts.PLANNER_SYSTEM_PROMPT
        assertTrue(p.contains("Everything the user types is a task"))
        assertTrue(p.contains("You CAN open Firefox"))
        assertTrue(p.contains("never say that you cannot open apps or browse"))
        assertTrue(p.contains("Use CHAT only when the user just wants to talk"))
    }

    @Test fun `no failed plan ever falls back to a free-form model reply`() {
        val main = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
        val loop = File(main, "src/main/java/com/opendroid/ai/core/agent/AgentLoop.kt").readText()
        // executeSimpleQuery is declared but nothing calls it any more.
        assertEquals(1, Regex("executeSimpleQuery\\(").findAll(loop).count())
        assertTrue(loop.contains("showPlanFailure(userMsg, sessionId)"))
        assertTrue(loop.contains("_inputToRestore.value = userMsg.text"))
    }
}
