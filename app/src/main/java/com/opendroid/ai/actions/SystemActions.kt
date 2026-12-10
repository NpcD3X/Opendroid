package com.opendroid.ai.actions

import com.opendroid.ai.core.guard.AppPolicy
import android.content.Context
import android.content.Intent
import android.util.Log
import com.opendroid.ai.actions.base.Action
import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.core.agent.AgentLoop
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SystemActions @Inject constructor(
    private val agentLoop: dagger.Lazy<AgentLoop>
) {

    fun getActions(): List<Action> = listOf(
        OpenAppAction(),
        AskUserAction(agentLoop),
        DisplayInfoAction()
    )

    private class OpenAppAction : Action {
        override val name: String = "OPEN_APP"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val appName = params["appName"] ?: return ActionResult(false, null, "appName parameter missing")
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            // Only allow-listed apps are ever considered; everything else is invisible here.
            val matchedPackage = pm.queryIntentActivities(mainIntent, 0)
                .filter { AppPolicy.isAllowed(it.activityInfo.packageName) }
                .find {
                    it.loadLabel(pm).toString().contains(appName, ignoreCase = true) ||
                        it.activityInfo.packageName.contains(appName, ignoreCase = true)
                }?.activityInfo?.packageName

            return if (matchedPackage != null) {
                val intent = pm.getLaunchIntentForPackage(matchedPackage)
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    // Wait 2 seconds for app transition to prevent race conditions in subsequent steps
                    kotlinx.coroutines.delay(2000)
                    ActionResult(true, "$appName is open!", null)
                } else {
                    ActionResult(false, null, "Launcher intent not found for $matchedPackage")
                }
            } else {
                ActionResult(false, null, "I can only open apps on the allowed list, and '$appName' is not one of them (or is not installed).")
            }
        }
    }

    private class AskUserAction(
        private val agentLoop: dagger.Lazy<AgentLoop>
    ) : Action {
        override val name: String = "ASK_USER"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val question = params["question"] ?: params["message"] ?: "Please provide the required information."
            agentLoop.get().onSpeakCallback?.invoke(question)
            try {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(context, question, android.widget.Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {}
            return askUserResult(agentLoop.get().awaitUserResponse().trim())
        }
    }

    /**
     * Non-blocking informational action. Shows message and auto-completes.
     * NEVER waits for user input. NEVER pauses plan execution.
     *
     * Handles: CHAT, DISPLAY_MESSAGE, SHOW_TOAST, SHOW_NOTIFICATION,
     *          LOG_INFO, INFORM_USER, NOTIFY_USER, etc.
     */
    private class DisplayInfoAction : Action {
        override val name: String = "DISPLAY_INFO"
        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val message = params["message"]
                ?: params["text"]
                ?: params["content"]
                ?: params["info"]
                ?: params["notification"]
                ?: "Done."

            Log.d("DisplayInfo", "Auto-completing info action: $message")

            // Show toast on UI thread (non-blocking)
            try {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {}

            // Return success IMMEDIATELY — never wait for user
            return ActionResult.Success(
                dataMap = mapOf(
                    "message" to message,
                    "displayed" to "true",
                    "autonomous" to "true"
                )
            )
        }
    }

    // ── CLIPBOARD ACTIONS ────────────────────────────────────

    // ── BROWSER ACTIONS ──────────────────────────────────────
}
