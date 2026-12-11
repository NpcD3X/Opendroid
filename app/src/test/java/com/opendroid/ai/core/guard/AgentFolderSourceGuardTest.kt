package com.opendroid.ai.core.guard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source scans for the agent folder. The folder is only reachable through [AgentFolder];
 * the three actions must not grow their own file or storage calls, and nothing else may
 * name the folder path.
 */
class AgentFolderSourceGuardTest {

    private val moduleDir: File = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
    private val mainDir = File(moduleDir, "src/main")
    private val ai = File(mainDir, "java/com/opendroid/ai")

    private fun mainKotlin() = mainDir.walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .toList()

    /** Source text without comment lines, so a sentence in a doc comment never counts as code. */
    private fun code(f: File) = f.readLines()
        .filterNot { it.trim().startsWith("*") || it.trim().startsWith("//") || it.trim().startsWith("/*") }
        .joinToString("\n")

    private val fileApis = Regex(
        "\\bFile\\s*\\(|\\bFiles\\.|FileInputStream|FileOutputStream|FileReader|FileWriter|" +
            "RandomAccessFile|\\blistFiles\\s*\\(|\\bmkdirs\\s*\\(|\\bopenFile(Output|Input)"
    )

    private val storageOrNetwork = Regex(
        "ContentResolver|MediaStore|Environment\\.|getExternalFilesDir|getExternalStorage|" +
            "openFile(Output|Input)|OkHttp|HttpURLConnection|Retrofit|WebView|java\\.net|" +
            "kotlinx\\.coroutines\\.io|Socket\\s*\\("
    )

    @Test fun `only AgentFolder opens the agent folder with file APIs`() {
        val users = mainKotlin().filter { it.name != "AgentFolder.kt" && code(it).contains("AgentFolder") }
        assertTrue("nothing uses AgentFolder", users.isNotEmpty())

        val offenders = users.filter { fileApis.containsMatchIn(code(it)) }
        assertEquals(emptyList<File>(), offenders)

        // The folder path is named in one place only.
        val named = mainKotlin().filter { it.name != "AgentFolder.kt" && code(it).contains("\"agent_folder\"") }
        assertEquals(emptyList<File>(), named)
    }

    @Test fun `the new code uses no external storage or network API`() {
        val newCode = listOf(
            File(ai, "core/storage/AgentFolder.kt"),
            File(ai, "actions/AgentFolderActions.kt")
        )
        newCode.forEach { f ->
            assertTrue("missing ${f.path}", f.isFile)
            val match = storageOrNetwork.find(code(f))
            if (match != null) org.junit.Assert.fail("${f.name} uses ${match.value}")
        }
    }

    @Test fun `file text is badged and kept out of memory and history`() {
        val loop = code(File(ai, "core/agent/AgentLoop.kt"))

        assertTrue(loop.contains("\"File text\""))
        assertTrue(loop.contains("badge != \"Page text\" && badge != \"File text\""))
        assertTrue(loop.contains("ExecutionHistoryPrivacy.sanitizeResult"))
        assertTrue(code(File(ai, "core/agent/ReEvaluationEngine.kt")).contains("\"file text\""))
    }

    @Test fun `the folder actions are the only names the dispatcher can reach`() {
        val actions = code(File(ai, "actions/AgentFolderActions.kt"))
        val names = Regex("override val name: String = \"([A-Z_]+)\"")
            .findAll(actions).map { it.groupValues[1] }.toSet()
        assertEquals(
            setOf("AGENT_FOLDER_LIST", "AGENT_FOLDER_READ", "AGENT_FOLDER_CREATE"),
            names
        )
        names.forEach { assertTrue(it, it in CoreActions.HANDLERS) }
        assertFalse(actions.contains("delete"))
    }
}
