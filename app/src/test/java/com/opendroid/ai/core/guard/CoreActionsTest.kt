package com.opendroid.ai.core.guard

import com.opendroid.ai.core.agent.ActionSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreActionsTest {
    @Test fun `the core set is exactly open app, click, type, scroll, enter, read screen, search, wait, ask, chat, folder`() {
        assertEquals(
            setOf("OPEN_APP", "CLICK_TEXT", "CLICK_ID", "TYPE_TEXT", "SCROLL", "PRESS_ENTER",
                "GET_SCREEN_TEXT", "SEARCH", "WAIT", "ASK_USER", "DISPLAY_INFO",
                "AGENT_FOLDER_LIST", "AGENT_FOLDER_READ", "AGENT_FOLDER_CREATE"),
            CoreActions.HANDLERS
        )
    }

    @Test fun `the schema the model sees holds only core actions`() {
        // DISPLAY_INFO is a handler only; the model asks for it as CHAT.
        assertEquals(CoreActions.SCHEMA_NAMES - "DISPLAY_INFO", ActionSchema.getAllActionNames().toSet())
    }

    @Test fun `removed actions are unknown to the schema`() {
        listOf("SEND_SMS", "CLICK_COORDINATES", "TYPE_ID", "DELETE_FILE", "WRITE_FILE", "READ_FILE", "INSTALL_APP",
            "TAKE_SCREENSHOT", "COPY_TO_CLIPBOARD", "GET_CLIPBOARD", "OPEN_URL", "OPEN_BROWSER", "TOGGLE_WIFI")
            .forEach { assertTrue(it, !ActionSchema.isValid(it)) }
    }

    @Test fun `every handler is in exactly one group, except open app which needs no group`() {
        val screen = CoreActions.SCREEN_ACTIONS
        val noScreen = CoreActions.NO_SCREEN_ACTIONS
        val folder = CoreActions.AGENT_FOLDER_ACTIONS

        // No handler may be in two groups, so a step can never be both gated and skipped.
        assertEquals(emptySet<String>(), screen.intersect(noScreen))
        assertEquals(emptySet<String>(), screen.intersect(folder))
        assertEquals(emptySet<String>(), noScreen.intersect(folder))

        // Every handler is accounted for: OPEN_APP is the one special case (it has no
        // screen gate of its own).
        assertEquals(CoreActions.HANDLERS, screen + noScreen + folder + "OPEN_APP")
    }

    @Test fun `agent folder actions need no foreground check but are still on the approved plan card`() {
        assertEquals(
            setOf("AGENT_FOLDER_LIST", "AGENT_FOLDER_READ", "AGENT_FOLDER_CREATE"),
            CoreActions.AGENT_FOLDER_ACTIONS
        )
        // No window gate: they never read or act on another app.
        assertEquals(emptySet<String>(), CoreActions.AGENT_FOLDER_ACTIONS.intersect(CoreActions.SCREEN_ACTIONS))
        // NO_SCREEN_ACTIONS are the steps that only talk. Folder steps must not be in it,
        // so each one is shown on the plan card like any other step.
        assertEquals(emptySet<String>(), CoreActions.AGENT_FOLDER_ACTIONS.intersect(CoreActions.NO_SCREEN_ACTIONS))
    }
}
