package com.opendroid.ai.actions

import android.content.Context
import com.opendroid.ai.actions.base.Action
import com.opendroid.ai.actions.base.ActionResult
import com.opendroid.ai.core.guard.ActionGuard
import com.opendroid.ai.core.storage.AgentFolder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The three agent-folder actions. Every one goes through [AgentFolder], the only class
 * that touches that folder on disk. A refusal (bad name, symlink, cap, overwrite, control
 * characters) is a [ActionResult.Declined]: the plan stops, with no fallback and no retry.
 */
@Singleton
class AgentFolderActions @Inject constructor(private val agentFolder: AgentFolder) {

    fun getActions(): List<Action> = listOf(
        ListAction(agentFolder),
        ReadAction(agentFolder),
        CreateAction(agentFolder)
    )

    private class ListAction(private val folder: AgentFolder) : Action {
        override val name: String = "AGENT_FOLDER_LIST"

        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult =
            when (val outcome = folder.list()) {
                is AgentFolder.Outcome.Listed -> {
                    val text = if (outcome.files.isEmpty()) {
                        "The agent folder is empty."
                    } else {
                        outcome.files.joinToString("\n") { "${it.name} (${it.bytes} bytes)" }
                    }
                    ActionResult.Success(
                        dataMap = mapOf(
                            "message" to text,
                            "count" to outcome.files.size.toString()
                        )
                    )
                }
                is AgentFolder.Outcome.Refused -> declined(outcome.reason)
                else -> ActionResult.Failure("Unexpected agent-folder result", "")
            }
    }

    private class ReadAction(private val folder: AgentFolder) : Action {
        override val name: String = "AGENT_FOLDER_READ"

        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val filename = params["filename"] ?: return ActionResult.Failure("filename parameter is missing")
            return when (val outcome = folder.read(filename)) {
                is AgentFolder.Outcome.Read -> ActionResult.Success(
                    dataMap = mapOf(
                        "message" to outcome.text,
                        "filename" to outcome.name,
                        "bytes" to outcome.bytes.toString()
                    )
                )
                is AgentFolder.Outcome.Refused -> declined(outcome.reason)
                else -> ActionResult.Failure("Unexpected agent-folder result", "")
            }
        }
    }

    private class CreateAction(private val folder: AgentFolder) : Action {
        override val name: String = "AGENT_FOLDER_CREATE"

        override suspend fun execute(params: Map<String, String>, context: Context): ActionResult {
            val filename = params["filename"] ?: return ActionResult.Failure("filename parameter is missing")
            val content = params["content"] ?: return ActionResult.Failure("content parameter is missing")
            return when (val outcome = folder.create(filename, content)) {
                is AgentFolder.Outcome.Created -> ActionResult.Success(
                    dataMap = mapOf(
                        "message" to "Created ${outcome.name} (${outcome.bytes} bytes).",
                        "filename" to outcome.name,
                        "bytes" to outcome.bytes.toString()
                    )
                )
                is AgentFolder.Outcome.Refused -> declined(outcome.reason)
                else -> ActionResult.Failure("Unexpected agent-folder result", "")
            }
        }
    }

}

/** A refusal is a hard stop, not a failure another step may recover from. */
private fun declined(reason: String): ActionResult.Declined =
    ActionResult.Declined(ActionGuard.STOP_PREFIX + reason)
