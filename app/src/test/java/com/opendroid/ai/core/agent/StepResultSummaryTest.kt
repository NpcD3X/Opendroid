package com.opendroid.ai.core.agent

import com.opendroid.ai.data.models.PlanStep
import com.opendroid.ai.data.models.StepStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StepResultSummaryTest {

    private fun done(action: String, result: String) =
        PlanStep(stepId = action, order = 1, description = "d", action = action, status = StepStatus.COMPLETED, result = result)

    @Test fun `a typed answer or any of our own result lines is never shown as page text`() {
        // The 8:54 message: an ASK_USER step used to return the user's own typed text as its result.
        listOf(
            done("ASK_USER", "yes please do the ten searches"),
            done("OPEN_APP", "Firefox is open!"),
            done("TYPE_TEXT", "Typed it in!"),
            done("DISPLAY_INFO", "Shown to you in the chat.")
        ).forEach { assertNull(it.action, StepResultSummary.reads(listOf(it))) }
    }

    @Test fun `text read from the screen is page text`() {
        val reads = StepResultSummary.reads(listOf(done("OPEN_APP", "Firefox is open!"), done("GET_SCREEN_TEXT", "Weather in Oslo: 3 degrees")))!!
        assertEquals("Weather in Oslo: 3 degrees", reads.text)
        assertEquals(StepResultSummary.Kind.PAGE, reads.kind)
    }

    @Test fun `text read from a file is file text`() {
        val reads = StepResultSummary.reads(listOf(done("AGENT_FOLDER_READ", "File text: notes.txt, 12 bytes")))!!
        assertEquals(StepResultSummary.Kind.FILE, reads.kind)
    }

    @Test fun `only completed steps count`() {
        assertNull(StepResultSummary.reads(listOf(done("GET_SCREEN_TEXT", "page words here").copy(status = StepStatus.FAILED))))
    }

    // ---- macros: nothing replays them, and nothing saves them any more ----

    private val main = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
        .let { File(it, "src/main/java/com/opendroid/ai") }

    @Test fun `the save-as-macro button and saving path are gone`() {
        val offenders = main.walkTopDown().filter { it.extension == "kt" }.filter {
            val t = it.readText()
            t.contains("saveCompletedTaskAsMacro") || t.contains("Save completed task as macro") ||
                t.contains("MacroRecording")
        }.map { it.name }.toList()
        assertEquals(emptyList<String>(), offenders)
        // The memory repository keeps its table helper (tables untouched); no screen or agent code calls it.
        val callers = main.walkTopDown().filter { it.extension == "kt" }
            .filter { it.readText().contains("macroDao.insertMacro") }.map { it.name }.toList()
        assertEquals(listOf("MemoryRepository.kt"), callers)
    }

    @Test fun `no code runs a stored macro`() {
        val files = main.walkTopDown().filter { it.extension == "kt" }.toList()
        // The sequence executor's execute(steps, context) is the only macro-style replay; the app never calls it.
        val callers = files.filter {
            val t = it.readText()
            t.contains("actionSequenceExecutor.execute(") || t.contains("sequenceExecutor.execute(")
        }.map { it.name }
        assertEquals(emptyList<String>(), callers)
        // And nothing reads stored macro rows to run them.
        val readers = files.filter {
            val t = it.readText()
            t.contains(".getMacro(") || t.contains("getMacroByName")
        }.map { it.name }.toSet() - setOf("MemoryRepository.kt", "ProceduralMemory.kt", "MacroDao.kt")
        assertEquals(emptySet<String>(), readers)
        // ProceduralMemory.getMacro is defined but has no caller.
        assertEquals(emptyList<String>(), files.filter { it.readText().contains(".getMacro(") }.map { it.name })
    }
}
