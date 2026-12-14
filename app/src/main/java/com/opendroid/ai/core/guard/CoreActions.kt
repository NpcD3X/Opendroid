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
        "SEARCH",
        "WAIT",
        "ASK_USER",
        "DISPLAY_INFO",
        "AGENT_FOLDER_LIST",
        "AGENT_FOLDER_READ",
        "AGENT_FOLDER_CREATE"
    )

    /** Names the model may use in a plan: the handlers plus CHAT, which is answered as DISPLAY_INFO. */
    val SCHEMA_NAMES: Set<String> = HANDLERS + "CHAT"

    /** Actions that act on the screen of another app (checked against the foreground app first). */
    val SCREEN_ACTIONS: Set<String> = setOf(
        "CLICK_TEXT", "CLICK_ID", "TYPE_TEXT", "SCROLL", "PRESS_ENTER", "GET_SCREEN_TEXT", "SEARCH"
    )

    /** Actions that only talk to the user or wait; they need no foreground check. */
    val NO_SCREEN_ACTIONS: Set<String> = setOf("ASK_USER", "DISPLAY_INFO", "WAIT")

    /**
     * Actions on the agent's own folder. They need no foreground/window check: they never
     * read or act on another app. They are still confirmed with the user like every other
     * step, so they are deliberately not in [NO_SCREEN_ACTIONS] (the set the agent skips
     * confirmation for).
     */
    val AGENT_FOLDER_ACTIONS: Set<String> = setOf(
        "AGENT_FOLDER_LIST", "AGENT_FOLDER_READ", "AGENT_FOLDER_CREATE"
    )

    /**
     * Actions that need a fresh fingerprint for every run, on top of the user's normal
     * step confirmation. Empty today because no core action sends, posts, deletes, pays
     * or installs. A future action must be added here as well as to [HANDLERS]; the
     * dispatcher/AgentLoop refuses it without the gate even if someone forgets.
     */
    val GATED_ACTIONS: Set<String> = emptySet()
}
