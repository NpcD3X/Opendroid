package com.opendroid.ai.data.repository

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.opendroid.ai.core.memory.ChatPageText
import com.opendroid.ai.data.db.MigrationTestApplication
import com.opendroid.ai.data.db.OpenDroidDatabase
import com.opendroid.ai.data.models.ChatMessage
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = MigrationTestApplication::class)
class PageTextInChatTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var database: OpenDroidDatabase
    private lateinit var repo: ConversationRepository

    private val pageText = "Secret page body: account 12345, balance 99.00 SECRET-MARKER"

    @Before fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, OpenDroidDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = ConversationRepository(database, database.conversationDao(), database.chatSessionDao())
    }

    @After fun tearDown() {
        database.close()
    }

    private fun summary(id: String = "m1") = ChatMessage(
        id = id,
        text = pageText,
        sender = ChatMessage.Sender.AGENT,
        modelBadge = "Page text"
    )

    private suspend fun store(sessionId: String) {
        val live = summary()
        val stored = live.copy(text = ChatPageText.storedLine(live.text.length), modelBadge = "System")
        repo.insertWithLiveText(sessionId, stored, live)
    }

    /** What is really in the table, without the live overlay. */
    private suspend fun inDatabase(sessionId: String) = repo.getLastMessages(sessionId, 50)

    @Test fun `the stored line is only a character count`() {
        assertEquals("Page text read: 0 characters", ChatPageText.storedLine(0))
        assertEquals("Page text read: 1 character", ChatPageText.storedLine(1))
        assertEquals("Page text read: 61 characters", ChatPageText.storedLine(61))
    }

    @Test fun `the chat shows the full page text while the user stays in the chat`() = runBlocking {
        val sessionId = repo.ensureCurrentSessionId()
        store(sessionId)

        val shown = repo.conversations.first()

        assertEquals(1, shown.size)
        assertEquals(pageText, shown[0].text)
        assertEquals("Page text", shown[0].modelBadge)
    }

    @Test fun `the table holds only the short line, never the page text`() = runBlocking {
        val sessionId = repo.ensureCurrentSessionId()
        store(sessionId)

        val rows = inDatabase(sessionId)

        assertEquals(1, rows.size)
        assertEquals("Page text read: ${pageText.length} characters", rows[0].text)
        assertFalse(rows.any { it.text.contains("SECRET-MARKER") })
        assertFalse(repo.getMessages(sessionId).first().any { it.text.contains("SECRET-MARKER") })
    }

    @Test fun `switching to another chat and back leaves only the short line`() = runBlocking {
        val first = repo.ensureCurrentSessionId()
        store(first)
        val second = repo.createSession("Other")

        repo.switchToSession(first)
        val shown = repo.conversations.first()

        assertEquals(listOf("Page text read: ${pageText.length} characters"), shown.map { it.text })
        assertTrue(second != first)
    }

    @Test fun `clearing the chat drops the live text too`() = runBlocking {
        val sessionId = repo.ensureCurrentSessionId()
        store(sessionId)

        repo.clearSession(sessionId)
        // A message with the same id arriving later must not resurrect the old text.
        repo.insertMessage(sessionId, ChatMessage("m1", "short", ChatMessage.Sender.AGENT))

        assertEquals("short", repo.conversations.first().single().text)
    }

    @Test fun `deleting a chat and wiping all history drop the live text`() = runBlocking {
        val first = repo.ensureCurrentSessionId()
        store(first)
        repo.clearAllSessions()
        repo.insertMessage(first, ChatMessage("m1", "short", ChatMessage.Sender.AGENT))
        assertEquals("short", repo.conversations.first().single().text)
    }

    @Test fun `other messages are unaffected`() = runBlocking {
        val sessionId = repo.ensureCurrentSessionId()
        repo.insertMessage(sessionId, ChatMessage("u1", "hello", ChatMessage.Sender.USER))
        store(sessionId)

        val shown = repo.conversations.first()

        assertEquals(listOf("hello", pageText), shown.map { it.text })
        assertEquals(listOf("hello", "Page text read: ${pageText.length} characters"), inDatabase(sessionId).map { it.text })
    }

    @Test fun `stored and live must be the same message`() {
        var failed = false
        try {
            runBlocking {
                val sessionId = repo.ensureCurrentSessionId()
                repo.insertWithLiveText(sessionId, summary("a"), summary("b"))
            }
        } catch (e: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test fun `the merge replaces only messages that have a live version`() {
        val a = ChatMessage("a", "stored a", ChatMessage.Sender.AGENT)
        val b = ChatMessage("b", "stored b", ChatMessage.Sender.AGENT)
        val liveB = b.copy(text = "live b")

        assertEquals(listOf(a, b), mergeLiveText(listOf(a, b), emptyMap()))
        assertEquals(listOf(a, liveB), mergeLiveText(listOf(a, b), mapOf("b" to liveB)))
        assertEquals(listOf(a), mergeLiveText(listOf(a), mapOf("zzz" to liveB)))
    }

    @Test fun `the agent saves a page-text summary only through the live path`() {
        val dir = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
        val loop = File(dir, "src/main/java/com/opendroid/ai/core/agent/AgentLoop.kt").readText()
        val branch = loop.substringAfter("if (badge == \"Page text\") {").substringBefore("} else {")

        assertTrue(branch.contains("ChatPageText.storedLine(summaryText.length)"))
        assertTrue(branch.contains("conversationRepository.insertWithLiveText(sessionId, stored, assistantMsg)"))
        assertFalse(branch.contains("insertMessage("))
        // The full text must not be stored in memory either (existing rule, kept).
        assertTrue(loop.contains("if (badge != \"Page text\" && badge != \"File text\") memoryManager.storeMessage"))
    }
}
