package com.opendroid.ai.actions

import android.content.Context
import com.opendroid.ai.accessibility.GenericAppAutomator
import com.opendroid.ai.actions.base.Action
import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.core.agent.SearchPageCheck
import com.opendroid.ai.core.agent.SearchQuery
import com.opendroid.ai.core.guard.ActionGuard
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay

@Singleton
class AdvancedControlActions @Inject constructor(
    private val actionGuard: ActionGuard
) {

    companion object {
        /** Hard ceiling for the WAIT action so a plan can never stall execution indefinitely. */
        private const val MAX_WAIT_MS = 10_000L

        /** The hint text of Firefox's search and address field. Not checked on a real phone yet. */
        private const val FIELD_HINT = "Search or enter address"
        private const val PAGE_WAIT_MS = 2_500L
        private const val BAR_OPEN_MS = 400L
        private const val NO_FIELD =
            "I could not find Firefox's search field. If Firefox shows a welcome or restore-tabs screen, close it yourself and ask again."
        private const val NO_SUBMIT = "I could not submit the search in Firefox."
    }

    fun getActions(): List<Action> = listOf(
        ClickTextAction(),
        ClickIdAction(),
        TypeTextAction(),
        ScrollAction(),
        GetScreenTextAction(actionGuard),
        SearchAction(actionGuard),
        PressEnterAction(),
        WaitAction()
    )

    private class ClickTextAction : Action {
        override val name: String = "CLICK_TEXT"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val text = params["text"] ?: return ActionResult(false, null, "text parameter is missing")
            val success = GenericAppAutomator.clickText(text)
            return ActionResult(success, if (success) "Tapped on '$text'!" else "Couldn't find '$text' to tap on.", null)
        }
    }

    private class ClickIdAction : Action {
        override val name: String = "CLICK_ID"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val viewId = params["viewId"] ?: return ActionResult(false, null, "viewId parameter is missing")
            val success = GenericAppAutomator.clickId(viewId)
            return ActionResult(success, if (success) "Tapped the element!" else "Couldn't find that element.", null)
        }
    }

    private class TypeTextAction : Action {
        override val name: String = "TYPE_TEXT"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val searchText = params["searchText"] ?: return ActionResult(false, null, "searchText parameter is missing")
            val content = params["content"] ?: ""
            val outcome = GenericAppAutomator.typeText(searchText, content)
            val message = when {
                !outcome.typed -> "Couldn't set the text in that field."
                outcome.overwrittenText != null ->
                    "Typed it in, replacing the field's previous text \"${outcome.overwrittenText.take(80)}\"."
                else -> "Typed it in!"
            }
            return ActionResult(outcome.typed, message, null)
        }
    }

    private class ScrollAction : Action {
        override val name: String = "SCROLL"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val direction = params["direction"] ?: "forward"
            val forward = direction.lowercase() == "forward"
            val success = GenericAppAutomator.scroll(forward)
            return ActionResult(success, if (success) "Scrolled $direction!" else "Can't scroll here.", null)
        }
    }

    private class GetScreenTextAction(private val guard: ActionGuard) : Action {
        override val name: String = "GET_SCREEN_TEXT"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val text = GenericAppAutomator.scrapeScreen()
            // Counted against the page text budget: cut and marked when over it.
            return ActionResult(true, guard.pageBudget.take(text.ifEmpty { "No text visible on screen" }), null)
        }
    }

    /**
     * One search, in Firefox's own search field: find the field, type the query, press Enter, wait,
     * read the page text. No intent, no URL and no new permission is involved. The screen is checked
     * again before every part (the guard pauses the run if anything but Firefox is in front), and each
     * part is tried at most twice before the task stops with a plain message. Nothing is improvised in
     * another app, and nothing here logs the query or the page text.
     */
    private class SearchAction(private val guard: ActionGuard) : Action {
        override val name: String = "SEARCH"

        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            SearchQuery.validateParams(params)?.let { return stop(it) }
            val query = params.getValue("query")

            // 1. Find the field and type the query. Each try: the field with the hint (an empty bar);
            // else the focused field (the bar already in edit mode); else tap the address bar (it shows
            // the URL on a results page) and type into the focused field. At most two tries.
            var typed = false
            for (attempt in 1..2) {
                guard.checkPart("TYPE_TEXT")?.let { return it }
                typed = GenericAppAutomator.typeText(FIELD_HINT, query).typed
                if (!typed) {
                    guard.checkPart("TYPE_TEXT")?.let { return it }
                    typed = GenericAppAutomator.typeInFocusedField(query)
                }
                if (!typed) {
                    guard.checkPart("CLICK_TEXT")?.let { return it }
                    if (GenericAppAutomator.tapAddressBar()) {
                        delay(BAR_OPEN_MS)
                        guard.checkPart("TYPE_TEXT")?.let { return it }
                        typed = GenericAppAutomator.typeInFocusedField(query)
                    }
                }
                guard.record("TYPE_TEXT", mapOf("content" to query), ActionResult(typed, null, null))
                if (typed) break
            }
            if (!typed) return stop(NO_FIELD)

            // 2. Press Enter.
            var submitted = false
            for (attempt in 1..2) {
                guard.checkPart("PRESS_ENTER")?.let { return it }
                submitted = GenericAppAutomator.pressEnter()
                guard.record("PRESS_ENTER", emptyMap(), ActionResult(submitted, null, null))
                if (submitted) break
            }
            if (!submitted) return stop(NO_SUBMIT)

            // 3 and 4. Wait for the page, then read it; one more wait and read if it is not usable yet.
            var problem: SearchPageCheck.Problem? = null
            for (attempt in 1..2) {
                delay(PAGE_WAIT_MS)
                guard.checkPart("GET_SCREEN_TEXT")?.let { return it }
                val raw = GenericAppAutomator.scrapeScreen()
                problem = SearchPageCheck.problemIn(raw)
                guard.record("GET_SCREEN_TEXT", emptyMap(), ActionResult(problem == null, null, null))
                if (problem == null) return ActionResult(true, guard.pageBudget.take(raw), null)
            }
            return stop(problem!!.message)
        }

        private fun stop(message: String) = ActionResult.Declined(ActionGuard.STOP_PREFIX + message)
    }

    private class PressEnterAction : Action {
        override val name: String = "PRESS_ENTER"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val success = GenericAppAutomator.pressEnter()
            return ActionResult(success, if (success) "Submitted!" else "Couldn't find a focused field to submit.", null)
        }
    }

    private class WaitAction : Action {
        override val name: String = "WAIT"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val requestedMs = params["durationMs"]?.toLongOrNull() ?: 2000L
            val clampedMs = requestedMs.coerceIn(0L, MAX_WAIT_MS)
            delay(clampedMs)
            return ActionResult(true, "Waited ${clampedMs}ms.", null)
        }
    }

}

