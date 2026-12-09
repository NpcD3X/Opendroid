package com.opendroid.ai.core.guard

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local record of what the agent did: one line per action, in one file per day, only ever
 * appended to. It holds the time, the action name, the app package and the outcome. It never
 * holds screen content, typed text, or the values of any parameter (typing is recorded as a
 * character count only).
 *
 * No agent action can open this folder: the file actions are gone from the registry and the
 * log is read only by the app's own log screen. Files older than [RETENTION_DAYS] days are
 * deleted by [cleanup].
 */
class ActionLogStore internal constructor(
    private val dir: File,
    private val clock: () -> Long
) {
    @Singleton
    class Provider @Inject constructor(@ApplicationContext context: Context) {
        val store = ActionLogStore(File(context.filesDir, DIR_NAME), System::currentTimeMillis)
    }

    data class Entry(val time: String, val action: String, val packageName: String, val outcome: String, val detail: String)

    private val lock = Any()

    fun append(action: String, packageName: String?, outcome: String, detail: String = "") {
        synchronized(lock) {
            try {
                dir.mkdirs()
                val now = clock()
                val line = listOf(
                    timeFormat().format(Date(now)),
                    clean(action),
                    clean(packageName ?: "-"),
                    clean(outcome),
                    clean(detail)
                ).joinToString("\t")
                File(dir, "${dayFormat().format(Date(now))}.log").appendText(line + "\n", Charsets.UTF_8)
            } catch (e: Exception) {
                // Logging must never break an action, and never shows content in a failure.
            }
        }
    }

    /** Newest first. */
    fun readAll(): List<Entry> = synchronized(lock) {
        val files = dir.listFiles { f -> f.name.endsWith(".log") }?.sortedByDescending { it.name }.orEmpty()
        files.flatMap { f ->
            f.readLines(Charsets.UTF_8).asReversed().mapNotNull { line ->
                val p = line.split("\t")
                if (p.size >= 5) Entry(p[0], p[1], p[2], p[3], p[4]) else null
            }
        }
    }

    /** Deletes day files older than [RETENTION_DAYS]. Returns how many were deleted. */
    fun cleanup(): Int = synchronized(lock) {
        val cutoff = dayFormat().format(Date(clock() - RETENTION_DAYS * DAY_MS))
        var deleted = 0
        dir.listFiles { f -> f.name.endsWith(".log") }?.forEach { f ->
            if (f.name.removeSuffix(".log") < cutoff && f.delete()) deleted++
        }
        deleted
    }

    private fun clean(s: String): String = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').take(MAX_FIELD)

    private fun dayFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    private fun timeFormat() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    companion object {
        const val DIR_NAME = "action_log"
        const val RETENTION_DAYS = 30L
        private const val DAY_MS = 24L * 60 * 60 * 1000
        private const val MAX_FIELD = 120
    }
}
