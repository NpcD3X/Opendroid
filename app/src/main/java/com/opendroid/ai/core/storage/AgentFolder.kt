package com.opendroid.ai.core.storage

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.channels.FileChannel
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
 * else: no delete, overwrite, append, rename, subfolders, links or other storage. (Internally
 * it writes each new file to a hidden temporary file and moves it into place, and removes
 * its own leftover temporary files; callers never see or reach those.)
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
            .filter { isListed(it) }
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
        removeStaleTemps()
        val existing = root.listFiles()?.filter { it.isFile } ?: return Outcome.Refused("I couldn't check the agent folder.")
        // The file limit counts exactly the files list() shows, so the two always agree.
        // The size limit counts every regular file in the folder.
        if (existing.count { isListed(it) } >= MAX_FILES) {
            return Outcome.Refused("The agent folder already holds $MAX_FILES files.")
        }
        val used = existing.sumOf { it.length() }
        if (used + bytes.size > MAX_TOTAL_BYTES) return Outcome.Refused("The agent folder is full (5 MB limit).")
        if (file.exists()) return Outcome.Refused("A file named $name already exists.")

        // Write to a hidden temporary file, then move it into place. A crash while writing
        // leaves only the temporary file (cleaned up on the next create), never a half-written
        // file under the real name. The move is without REPLACE_EXISTING and without
        // ATOMIC_MOVE, because an atomic rename would silently replace an existing file; this
        // way it fails if the name exists, which is the overwrite guard.
        val temp = File(root, TEMP_PREFIX + randomSuffix())
        try {
            FileChannel.open(
                temp.toPath(),
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
            ).use { channel ->
                val buffer = ByteBuffer.wrap(bytes)
                while (buffer.hasRemaining()) channel.write(buffer)
                channel.force(true)
            }
            Files.move(temp.toPath(), file.toPath())
        } catch (e: FileAlreadyExistsException) {
            discard(temp)
            return Outcome.Refused("A file named $name already exists.")
        } catch (e: Exception) {
            discard(temp)
            return Outcome.Refused("I couldn't create that file.")
        }
        Outcome.Created(name, bytes.size)
    }

    /** True for exactly the files [list] shows: a regular, non-link file with a valid name. */
    private fun isListed(file: File): Boolean =
        file.isFile && !Files.isSymbolicLink(file.toPath()) && nameProblem(file.name) == null

    private fun discard(temp: File) {
        try {
            Files.deleteIfExists(temp.toPath())
        } catch (_: Exception) {
        }
    }

    private fun removeStaleTemps() {
        root.listFiles()?.forEach { child ->
            if (child.name.startsWith(TEMP_PREFIX) && child.isFile && !Files.isSymbolicLink(child.toPath())) {
                discard(child)
            }
        }
    }

    private fun randomSuffix(): String {
        val bytes = ByteArray(8).also { java.security.SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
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

        private const val TEMP_PREFIX = ".tmp-"
        private val NAME = Regex("^[A-Za-z0-9._-]{1,64}$")

        /**
         * A model-supplied file name as it may appear in the action log: a valid name as is,
         * anything else only as a length, so unchecked text never reaches the log.
         */
        fun logName(raw: String?): String {
            val name = raw.orEmpty()
            return if (name.isEmpty() || NAME.matches(name)) name else "(invalid name, ${name.length} characters)"
        }
        private const val NAME_REASON = "I can only use a simple file name of letters, digits, dot, dash or underscore, ending in .txt or .md."
        private const val FOLDER_REASON = "The agent folder is not a normal folder, so I stopped."
    }
}
