package com.opendroid.ai.core.guard

import com.opendroid.ai.core.agent.ActionSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreActionsTest {
    @Test fun `the core set is exactly open app, click, type, scroll, enter, read screen, wait, ask, chat`() {
        assertEquals(
            setOf("OPEN_APP", "CLICK_TEXT", "CLICK_ID", "TYPE_TEXT", "SCROLL", "PRESS_ENTER",
                "GET_SCREEN_TEXT", "WAIT", "ASK_USER", "DISPLAY_INFO"),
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

    @Test fun `screen and no-screen groups cover every handler except open app`() {
        assertEquals(
            CoreActions.HANDLERS - "OPEN_APP",
            CoreActions.SCREEN_ACTIONS + CoreActions.NO_SCREEN_ACTIONS
        )
    }
}
