package com.opendroid.ai.actions

import android.content.Context
import com.opendroid.ai.accessibility.GenericAppAutomator
import com.opendroid.ai.actions.base.Action
import com.opendroid.ai.actions.base.ActionResult
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay

@Singleton
class AdvancedControlActions @Inject constructor() {

    companion object {
        /** Hard ceiling for the WAIT action so a plan can never stall execution indefinitely. */
        private const val MAX_WAIT_MS = 10_000L
    }

    fun getActions(): List<Action> = listOf(
        ClickTextAction(),
        ClickIdAction(),
        TypeTextAction(),
        ScrollAction(),
        GetScreenTextAction(),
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

    private class GetScreenTextAction : Action {
        override val name: String = "GET_SCREEN_TEXT"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val text = GenericAppAutomator.scrapeScreen()
            return ActionResult(true, text.ifEmpty { "No text visible on screen" }, null)
        }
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

