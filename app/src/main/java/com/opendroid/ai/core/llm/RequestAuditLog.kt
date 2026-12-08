package com.opendroid.ai.core.llm

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local, append-only record of each model request: time, model, provider,
 * region and request size. Never content, never keys. Stays on the phone.
 * (Encrypted at rest in PR 9.)
 */
@Singleton
class RequestAuditLog(private val file: File) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(File(context.filesDir, "request_audit.jsonl"))

    @Synchronized
    fun append(model: String, provider: String, region: String, requestBytes: Int, outcome: String) {
        runCatching { file.appendText(format(Instant.now().toString(), model, provider, region, requestBytes, outcome) + "\n") }
    }

    companion object {
        fun format(time: String, model: String, provider: String, region: String, bytes: Int, outcome: String): String =
            """{"t":"${esc(time)}","model":"${esc(model)}","provider":"${esc(provider)}","region":"${esc(region)}","bytes":$bytes,"outcome":"${esc(outcome)}"}"""

        private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
    }
}
