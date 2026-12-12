package com.opendroid.ai.core.memory

/**
 * The only thing about page text that is written to the conversations table: a short line with
 * the number of characters. The text itself is shown live in the chat (memory only) and is gone
 * after the user leaves that chat or the app restarts.
 */
object ChatPageText {
    fun storedLine(characters: Int): String =
        "Page text read: $characters ${if (characters == 1) "character" else "characters"}"
}
