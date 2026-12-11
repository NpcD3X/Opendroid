package com.opendroid.ai.core.storage

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The agent's one folder: `filesDir/agent_folder/`, flat, plain text only.
 *
 * This is the only class that opens a [File] for that folder. The three AGENT_FOLDER_*
 * actions call it; nothing else does. It can list, read and create a file, and nothing
 * else: no delete, overwrite, append, rename, subfolders, links or other storage.
 *
 * Every name is re-checked on each call, the canonical path must be a direct child of the
 * folder, and a symlink is refused, so a hostile name cannot reach outside the folder.
 */
@Singleton
class AgentFolder internal constructor(private val root: File) {

    @Inject
    constructor(@ApplicationContext context: Context) : this(File(context.filesDir, DIR_NAME))

    sealed class Outcome {
        data class Listed(val files: List<Entry>) : Outcome()
        data class Read(val name: String, val text: String, val bytes: Int) : Outcome()
        data class Created(val name: String, val bytes: Int) : Outcome()
        data class Refused(val reason: String) : Outcome()
    }

    /** A file's name and size in bytes; never its content. */
    data class Entry(val name: String, val bytes: Long)

    private val lock = Any()

    fun list(): Outcome = synchronized(lock) {
        rootProblem()?.let { return Outcome.Refused(it) }
        if (!root.exists()) return Outcome.Listed(emptyList())
        val children = root.listFiles() ?: return Outcome.Refused("I couldn't list the agent folder.")
        val files = children
            .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) && nameProblem(it.name) == null }
            .sortedBy { it.name }
            .take(MAX_FILES)
            .map { Entry(it.name, it.length()) }
        Outcome.Listed(files)
    }

    fun read(name: String): Outcome = synchronized(lock) {
        nameProblem(name)?.let { return Outcome.Refused(it) }
        rootProblem()?.let { return Outcome.Refused(it) }
        val file = resolve(name) ?: return Outcome.Refused(NAME_REASON)
        if (!file.exists()) return Outcome.Refused("There is no file named $name.")
        if (!file.isFile) return Outcome.Refused(NAME_REASON)
        if (file.length() > MAX_FILE_BYTES) return Outcome.Refused("That file is larger than 64 KB.")
        val bytes = try {
            Files.readAllBytes(file.toPath())
        } catch (e: Exception) {
            return Outcome.Refused("I couldn't read that file.")
        }
        if (bytes.size > MAX_FILE_BYTES) return Outcome.Refused("That file is larger than 64 KB.")
        val text = decodeText(bytes) ?: return Outcome.Refused("That file is not valid UTF-8 text.")
        Outcome.Read(name, text, bytes.size)
    }

    fun create(name: String, content: String): Outcome = synchronized(lock) {
        nameProblem(name)?.let { return Outcome.Refused(it) }
        contentProblem(content)?.let { return Outcome.Refused(it) }
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_FILE_BYTES) return Outcome.Refused("A file can hold at most 64 KB of text.")

        rootProblem()?.let { return Outcome.Refused(it) }
        if (!root.exists()) {
            try {
                Files.createDirectories(root.toPath())
            } catch (e: Exception) {
                return Outcome.Refused("I couldn't make the agent folder.")
            }
        }
        rootProblem()?.let { return Outcome.Refused(it) }

        val file = resolve(name) ?: return Outcome.Refused(NAME_REASON)
        val existing = root.listFiles()?.filter { it.isFile } ?: return Outcome.Refused("I couldn't check the agent folder.")
        if (existing.size >= MAX_FILES) return Outcome.Refused("The agent folder already holds $MAX_FILES files.")
        val used = existing.sumOf { it.length() }
        if (used + bytes.size > MAX_TOTAL_BYTES) return Outcome.Refused("The agent folder is full (5 MB limit).")

        try {
            // CREATE_NEW is the overwrite guard itself: the open fails if the name exists,
            // even if it was created between the checks above.
            Files.newOutputStream(
                file.toPath(),
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
            ).use { it.write(bytes) }
        } catch (e: FileAlreadyExistsException) {
            return Outcome.Refused("A file named $name already exists.")
        } catch (e: Exception) {
            return Outcome.Refused("I couldn't create that file.")
        }
        Outcome.Created(name, bytes.size)
    }

    /** The canonical file only if [name] is a direct child of the folder and not a symlink. */
    private fun resolve(name: String): File? {
        return try {
            val folder = root.canonicalFile
            val target = File(folder, name)
            val canonical = target.canonicalFile
            when {
                canonical.parentFile != folder -> null
                canonical.name != name -> null
                Files.isSymbolicLink(target.toPath()) -> null
                else -> target
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun rootProblem(): String? {
        return try {
            val path = root.toPath()
            when {
                Files.isSymbolicLink(path) -> FOLDER_REASON
                root.exists() && !root.isDirectory -> FOLDER_REASON
                else -> null
            }
        } catch (e: Exception) {
            FOLDER_REASON
        }
    }

    private fun nameProblem(name: String): String? {
        if (name.length !in 1..64) return NAME_REASON
        if (!NAME.matches(name)) return NAME_REASON
        if (name.startsWith('.')) return NAME_REASON
        if (name.contains("..")) return NAME_REASON
        if (!name.endsWith(".txt") && !name.endsWith(".md")) return NAME_REASON
        return null
    }

    private fun contentProblem(content: String): String? {
        for (ch in content) {
            if (ch == '\n' || ch == '\r' || ch == '\t') continue
            if (ch.isISOControl()) return "Text with control characters can't be saved."
        }
        return null
    }

    private fun decodeText(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (e: CharacterCodingException) {
        null
    }

    companion object {
        const val DIR_NAME = "agent_folder"
        const val MAX_FILES = 100
        const val MAX_FILE_BYTES = 64 * 1024
        const val MAX_TOTAL_BYTES = 5 * 1024 * 1024

        private val NAME = Regex("^[A-Za-z0-9._-]{1,64}$")
        private const val NAME_REASON = "I can only use a simple file name of letters, digits, dot, dash or underscore, ending in .txt or .md."
        private const val FOLDER_REASON = "The agent folder is not a normal folder, so I stopped."
    }
}
