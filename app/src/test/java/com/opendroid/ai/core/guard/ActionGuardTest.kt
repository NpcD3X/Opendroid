package com.opendroid.ai.core.guard

import com.opendroid.ai.actions.base.ActionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActionGuardTest {
    @get:Rule val tmp = TemporaryFolder()

    private val allowed = ScreenGate.Decision.Allowed("org.mozilla.firefox")
    private val blocked = ScreenGate.Decision.Paused("The app in front is not on the allowed list, so I stopped and did not look at it.")

    private fun guard(decision: () -> ScreenGate.Decision) =
        ActionGuard(ActionLogStore(tmp.newFolder(), System::currentTimeMillis)).also { it.gate = decision }

    private fun ok(msg: String = "done") = ActionResult(true, msg, null)

    @Test fun `blind rule - a screen action never runs while another app is in front`() = runBlocking {
        val g = guard { blocked }
        CoreActions.SCREEN_ACTIONS.forEach { action ->
            var ran = false
            val r = g.run(action, emptyMap()) { ran = true; ok("SECRET SCREEN TEXT") }
            assertFalse("$action ran", ran)
            assertTrue(action, r is ActionResult.Declined)
            assertFalse(action, (r.error ?: "").contains("SECRET"))
        }
    }

    @Test fun `nothing is sent to the model when the foreground app is not allowed`() = runBlocking {
        // The model only ever sees an action's result. With the app not allowed, the read action
        // is never called, so its text cannot reach the result that goes to the model.
        val g = guard { blocked }
        var readCalled = false
        val r = g.run("GET_SCREEN_TEXT", emptyMap()) { readCalled = true; ok("password: hunter2") }
        assertFalse(readCalled)
        assertEquals(null, r.data)
        assertTrue(r.error!!.startsWith(ActionGuard.STOP_PREFIX))
    }

    @Test fun `screen actions run when Firefox is in front`() = runBlocking {
        val g = guard { allowed }
        val r = g.run("GET_SCREEN_TEXT", emptyMap()) { ok("page text") }
        assertTrue(r.success)
        assertEquals("page text", r.data)
    }

    @Test fun `talking and waiting do not need the foreground check`() = runBlocking {
        val g = guard { blocked }
        listOf("ASK_USER", "DISPLAY_INFO", "WAIT").forEach { assertTrue(it, g.run(it, emptyMap()) { ok() }.success) }
    }

    @Test fun `agent folder actions need no foreground check`() = runBlocking {
        val g = guard { blocked }
        CoreActions.AGENT_FOLDER_ACTIONS.forEach { action ->
            assertTrue(action, g.run(action, emptyMap()) { ok("folder") }.success)
        }
    }

    @Test fun `stop switch blocks everything until the next task`() = runBlocking {
        val g = guard { allowed }
        g.stop()
        assertTrue(g.run("WAIT", emptyMap()) { ok() } is ActionResult.Declined)
        g.beginTask()
        assertTrue(g.run("WAIT", emptyMap()) { ok() }.success)
    }

    @Test fun `step limit stops the task`() = runBlocking {
        val g = guard { allowed }
        repeat(ActionGuard.MAX_STEPS) { assertTrue(g.run("WAIT", emptyMap()) { ok() }.success) }
        val r = g.run("WAIT", emptyMap()) { ok() }
        assertTrue(r is ActionResult.Declined)
        g.beginTask()
        assertTrue(g.run("WAIT", emptyMap()) { ok() }.success)
    }

    @Test fun `a failed typing step is a hard stop with no keyboard or clipboard fallback`() = runBlocking {
        val g = guard { allowed }
        val r = g.run("TYPE_TEXT", mapOf("content" to "hello")) { ActionResult(false, null, "no field") }
        assertTrue(r is ActionResult.Declined)
        assertTrue(r.error!!.contains("did not open the keyboard or use the clipboard"))
    }

    @Test fun `a failed open-app step is a hard stop`() = runBlocking {
        val g = guard { allowed }
        assertTrue(g.run("OPEN_APP", mapOf("appName" to "Settings")) { ActionResult(false, null, "not allowed") } is ActionResult.Declined)
    }

    @Test fun `a failed click is an ordinary failure`() = runBlocking {
        val g = guard { allowed }
        assertTrue(g.run("CLICK_TEXT", emptyMap()) { ActionResult(false, null, "not found") } is ActionResult.Failure)
    }

    @Test fun `page text is never written to the action log`() = runBlocking {
        val dir = tmp.newFolder()
        val store = ActionLogStore(dir, System::currentTimeMillis)
        val g = ActionGuard(store).also { it.gate = { allowed } }

        g.run("GET_SCREEN_TEXT", emptyMap()) {
            ActionResult.Success(mapOf("message" to "SECRET PAGE TEXT"))
        }

        val text = dir.listFiles()!!.joinToString { it.readText() }
        assertTrue(text.contains("GET_SCREEN_TEXT"))
        assertFalse(text.contains("SECRET PAGE TEXT"))
    }

    @Test fun `agent folder actions log the file and size, never the text`() = runBlocking {
        val dir = tmp.newFolder()
        val store = ActionLogStore(dir, System::currentTimeMillis)
        val g = ActionGuard(store).also { it.gate = { allowed } }
        val secret = "my-secret-note"

        g.run("AGENT_FOLDER_CREATE", mapOf("filename" to "notes.txt", "content" to secret)) {
            ActionResult.Success(
                mapOf(
                    "message" to "Created notes.txt (${secret.length} bytes).",
                    "filename" to "notes.txt",
                    "bytes" to secret.length.toString()
                )
            )
        }
        g.run("AGENT_FOLDER_READ", mapOf("filename" to "notes.txt")) {
            ActionResult.Success(
                mapOf(
                    "message" to secret,
                    "filename" to "notes.txt",
                    "bytes" to secret.length.toString()
                )
            )
        }

        val text = dir.listFiles()!!.joinToString { it.readText() }
        assertTrue(text.contains("AGENT_FOLDER_CREATE"))
        assertTrue(text.contains("AGENT_FOLDER_READ"))
        assertTrue(text.contains("file=notes.txt bytes=${secret.length}"))
        assertFalse(text.contains("secret"))
    }

    @Test fun `typed text is logged as a count, never the text`() = runBlocking {
        val dir = tmp.newFolder()
        val store = ActionLogStore(dir, System::currentTimeMillis)
        val g = ActionGuard(store).also { it.gate = { allowed } }
        g.run("TYPE_TEXT", mapOf("content" to "my secret sentence")) { ok() }
        val text = dir.listFiles()!!.joinToString { it.readText() }
        assertTrue(text.contains("chars=18"))
        assertFalse(text.contains("secret"))
    }

    @Test fun `the action log never holds a model-supplied file name that is not a valid name`() = runBlocking {
        val dir = tmp.newFolder()
        val g = ActionGuard(ActionLogStore(dir, System::currentTimeMillis)).also { it.gate = { allowed } }
        val hostile = "x".repeat(5_000) + "\nINJECTED\tFIELD"

        g.run("AGENT_FOLDER_READ", mapOf("filename" to hostile)) { ActionResult(false, null, "refused") }
        g.run("AGENT_FOLDER_READ", mapOf("filename" to "notes.txt")) { ok() }

        val log = dir.walkTopDown().filter { it.isFile }.joinToString("\n") { it.readText() }
        assertFalse(log.contains("INJECTED"))
        assertFalse(log.contains("x".repeat(100)))
        assertTrue(log.contains("file=(invalid name, ${hostile.length} characters)"))
        assertTrue(log.contains("file=notes.txt"))
    }
}
