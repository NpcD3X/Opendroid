package com.opendroid.ai.actions

import android.content.Context
import android.content.ContextWrapper
import com.opendroid.ai.actions.base.Action
import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.core.guard.ActionGuard
import com.opendroid.ai.core.storage.AgentFolder
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgentFolderActionsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val context: Context = ContextWrapper(null)

    // Created per test: TemporaryFolder has no root yet when the test object is constructed.
    private val actions: Map<String, Action>
        get() = AgentFolderActions(AgentFolder(File(tmp.root, AgentFolder.DIR_NAME)))
            .getActions()
            .associateBy { it.name }

    private fun action(name: String): Action = actions.getValue(name)

    private fun declined(result: ActionResult): ActionResult.Declined {
        assertTrue("expected a refusal, got $result", result is ActionResult.Declined)
        assertTrue(result.error!!.startsWith(ActionGuard.STOP_PREFIX))
        return result as ActionResult.Declined
    }

    @Test fun `an empty folder lists successfully`() = runBlocking {
        val result = action("AGENT_FOLDER_LIST").execute(emptyMap(), context)
        assertTrue(result.success)
        assertEquals("The agent folder is empty.", result.data)
    }

    @Test fun `create then list and read goes only through AgentFolder`() = runBlocking {
        val created = action("AGENT_FOLDER_CREATE").execute(
            mapOf("filename" to "notes.txt", "content" to "hello\nworld"),
            context
        )
        assertTrue(created.success)
        assertEquals("Created notes.txt (11 bytes).", created.data)
        assertFalse(created.data!!.contains("hello"))

        val listed = action("AGENT_FOLDER_LIST").execute(emptyMap(), context)
        assertTrue(listed.success)
        assertEquals("notes.txt (11 bytes)", listed.data)

        val read = action("AGENT_FOLDER_READ").execute(mapOf("filename" to "notes.txt"), context)
        assertTrue(read.success)
        assertEquals("hello\nworld", read.data)
        assertEquals("11", (read as ActionResult.Success).dataMap["bytes"])
    }

    @Test fun `an overwrite refusal is a Declined hard stop`() = runBlocking {
        assertTrue(
            action("AGENT_FOLDER_CREATE").execute(
                mapOf("filename" to "notes.txt", "content" to "first"), context
            ).success
        )

        val again = action("AGENT_FOLDER_CREATE").execute(
            mapOf("filename" to "notes.txt", "content" to "second"), context
        )
        declined(again)

        val read = action("AGENT_FOLDER_READ").execute(mapOf("filename" to "notes.txt"), context)
        assertEquals("first", read.data)
    }

    @Test fun `path attacks and control characters are Declined`() = runBlocking {
        listOf("../escape.txt", "/sdcard/escape.txt", ".hidden.txt", "notes.pdf", "%2e%2e/escape.txt")
            .forEach { name ->
                declined(action("AGENT_FOLDER_READ").execute(mapOf("filename" to name), context))
                declined(action("AGENT_FOLDER_CREATE").execute(mapOf("filename" to name, "content" to "x"), context))
            }

        declined(
            action("AGENT_FOLDER_CREATE").execute(
                mapOf("filename" to "bad.txt", "content" to "a\u0000b"),
                context
            )
        )
        Unit
    }

    @Test fun `reading a missing file is Declined`() = runBlocking {
        declined(action("AGENT_FOLDER_READ").execute(mapOf("filename" to "missing.txt"), context))
        Unit
    }
}
