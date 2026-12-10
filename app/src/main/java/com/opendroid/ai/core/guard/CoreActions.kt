package com.opendroid.ai.core.guard

/**
 * The only actions the agent can run. Anything else is refused by the dispatcher,
 * whatever the model asks for and whatever alias it uses.
 */
object CoreActions {
    /** Handler names registered in the dispatcher. */
    val HANDLERS: Set<String> = setOf(
        "OPEN_APP",
        "CLICK_TEXT",
        "CLICK_ID",
        "TYPE_TEXT",
        "SCROLL",
        "PRESS_ENTER",
        "GET_SCREEN_TEXT",
        "WAIT",
        "ASK_USER",
        "DISPLAY_INFO"
    )

    /** Names the model may use in a plan: the handlers plus CHAT, which is answered as DISPLAY_INFO. */
    val SCHEMA_NAMES: Set<String> = HANDLERS + "CHAT"

    /** Actions that act on the screen of another app (checked against the foreground app first). */
    val SCREEN_ACTIONS: Set<String> = setOf(
        "CLICK_TEXT", "CLICK_ID", "TYPE_TEXT", "SCROLL", "PRESS_ENTER", "GET_SCREEN_TEXT"
    )

    /** Actions that only talk to the user or wait; they need no foreground check. */
    val NO_SCREEN_ACTIONS: Set<String> = setOf("ASK_USER", "DISPLAY_INFO", "WAIT")
}
