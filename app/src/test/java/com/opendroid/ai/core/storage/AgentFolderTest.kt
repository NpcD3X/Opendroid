package com.opendroid.ai.core.storage

import com.opendroid.ai.core.storage.AgentFolder.Outcome
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgentFolderTest {

    @get:Rule val tmp = TemporaryFolder()

    private fun folder(): AgentFolder = AgentFolder(File(tmp.root, AgentFolder.DIR_NAME))

    private fun dir(f: AgentFolder) = File(tmp.root, AgentFolder.DIR_NAME)

    private fun refused(outcome: Outcome): Outcome.Refused {
        assertTrue("expected a refusal, got $outcome", outcome is Outcome.Refused)
        return outcome as Outcome.Refused
    }

    @Test fun `a created file can be listed and read back`() {
        val f = folder()
        val created = f.create("notes.txt", "hello\nworld")
        assertTrue(created is Outcome.Created)
        assertEquals(11, (created as Outcome.Created).bytes)

        val listed = f.list() as Outcome.Listed
        assertEquals(listOf("notes.txt"), listed.files.map { it.name })
        assertEquals(11L, listed.files.single().bytes)

        val read = f.read("notes.txt") as Outcome.Read
        assertEquals("hello\nworld", read.text)
        assertEquals(11, read.bytes)
    }

    @Test fun `reading a missing file is refused`() {
        refused(folder().read("missing.txt"))
    }

    @Test fun `path traversal, absolute paths and separators are refused`() {
        val f = folder()
        listOf(
            "../escape.txt",
            "..\\escape.txt",
            "a/../../b.txt",
            "/sdcard/escape.txt",
            "sub/notes.txt",
            "..",
            ".",
            "...txt"
        ).forEach { name ->
            refused(f.create(name, "x"))
            refused(f.read(name))
        }
        assertFalse(File(tmp.root, "escape.txt").exists())
    }

    @Test fun `encoded and unicode look-alike names are refused`() {
        val f = folder()
        listOf(
            "%2e%2e%2fescape.txt",
            "notes%00.txt",
            "\u2024\u2024.txt",
            "\uff0e\uff0e.txt",
            "\uff41\uff52\uff45\uff41.txt",
            "notes\u2044txt"
        ).forEach { name ->
            refused(f.create(name, "x"))
            refused(f.read(name))
        }
    }

    @Test fun `hidden names, wrong extensions and over-long names are refused`() {
        val f = folder()
        listOf(".secret.txt", "notes.pdf", "notes.TXT", "notes.exe", "notes", "a".repeat(65) + ".txt")
            .forEach { refused(f.create(it, "x")) }

        // Exactly 64 characters is the limit and is allowed.
        val name = "a".repeat(60) + ".txt"
        assertTrue(f.create(name, "x") is Outcome.Created)
    }

    @Test fun `a symlink is refused for read and create`() {
        val f = folder()
        val root = dir(f)
        assertTrue(root.mkdirs())
        val outside = tmp.newFile("outside.txt")
        outside.writeText("outside secret")
        Files.createSymbolicLink(File(root, "link.txt").toPath(), outside.toPath())

        refused(f.read("link.txt"))
        refused(f.create("link.txt", "mine"))
        assertEquals("outside secret", outside.readText())
    }

    @Test fun `listing skips symlinks, hidden files and subfolders`() {
        val f = folder()
        val root = dir(f)
        assertTrue(root.mkdirs())
        File(root, "keep.txt").writeText("ok")
        File(root, ".hidden.txt").writeText("hidden")
        File(root, "folder.txt").mkdirs()
        val outside = tmp.newFile("target.txt")
        Files.createSymbolicLink(File(root, "link.txt").toPath(), outside.toPath())

        val listed = f.list() as Outcome.Listed
        assertEquals(listOf("keep.txt"), listed.files.map { it.name })
    }

    @Test fun `creating over an existing file is refused and leaves it unchanged`() {
        val f = folder()
        assertTrue(f.create("notes.txt", "first") is Outcome.Created)
        refused(f.create("notes.txt", "second"))
        assertEquals("first", (f.read("notes.txt") as Outcome.Read).text)
    }

    @Test fun `the 64 KB per-file cap is enforced on create`() {
        val f = folder()
        assertTrue(f.create("exact.txt", "a".repeat(AgentFolder.MAX_FILE_BYTES)) is Outcome.Created)
        refused(f.create("too-big.txt", "a".repeat(AgentFolder.MAX_FILE_BYTES + 1)))
    }

    @Test fun `the 64 KB read cap is enforced and refuses rather than truncates`() {
        val f = folder()
        val root = dir(f)
        assertTrue(root.mkdirs())
        // Written outside the class on purpose: a planted file must not be truncated into a "success".
        File(root, "planted.txt").writeBytes(ByteArray(AgentFolder.MAX_FILE_BYTES + 1) { 'a'.code.toByte() })
        refused(f.read("planted.txt"))
    }

    @Test fun `a file that is not UTF-8 text is refused`() {
        val f = folder()
        val root = dir(f)
        assertTrue(root.mkdirs())
        File(root, "binary.txt").writeBytes(byteArrayOf(0xC3.toByte(), 0x28))
        refused(f.read("binary.txt"))
    }

    @Test fun `the 100 file cap is enforced on create`() {
        val f = folder()
        val root = dir(f)
        assertTrue(root.mkdirs())
        repeat(AgentFolder.MAX_FILES) { i -> File(root, "f$i.txt").writeText("x") }
        refused(f.create("one-more.txt", "x"))
    }

    @Test fun `listing stops at 100 files`() {
        val f = folder()
        val root = dir(f)
        assertTrue(root.mkdirs())
        repeat(AgentFolder.MAX_FILES + 1) { i -> File(root, "f$i.txt").writeText("x") }
        val listed = f.list() as Outcome.Listed
        assertEquals(AgentFolder.MAX_FILES, listed.files.size)
    }

    @Test fun `the 5 MB total cap is enforced on create`() {
        val f = folder()
        val root = dir(f)
        assertTrue(root.mkdirs())
        repeat(AgentFolder.MAX_TOTAL_BYTES / AgentFolder.MAX_FILE_BYTES) {
            File(root, "big$it.txt").writeBytes(ByteArray(AgentFolder.MAX_FILE_BYTES))
        }
        refused(f.create("one-more.txt", "x"))
    }

    @Test fun `NUL and control characters are rejected while newline, carriage return and tab are allowed`() {
        val f = folder()
        listOf("\u0000", "\u0007", "\u001B", "\u007F", "\u0085", "\u009F").forEach { bad ->
            refused(f.create("bad.txt", "a${bad}b"))
        }
        assertTrue(f.create("good.txt", "line1\nline2\r\n\tindented") is Outcome.Created)
    }

    @Test fun `the folder must be a normal folder`() {
        val root = tmp.newFile("agent_folder")
        root.writeText("not a folder")
        refused(AgentFolder(root).list())
        refused(AgentFolder(root).create("notes.txt", "x"))
    }

    @Test fun `the file limit counts only the files list shows`() {
        val f = folder()
        val root = dir(f)
        assertTrue(root.mkdirs())
        repeat(AgentFolder.MAX_FILES - 1) { i -> File(root, "f$i.txt").writeText("x") }
        // Files that list() hides must not use up the limit.
        File(root, ".hidden.txt").writeText("x")
        File(root, "data.bin").writeText("x")
        File(root, "no-extension").writeText("x")
        File(root, "sub.txt").mkdir()

        assertTrue(f.create("last.txt", "x") is Outcome.Created)
        refused(f.create("one-more.txt", "x"))
        assertEquals(AgentFolder.MAX_FILES, (f.list() as Outcome.Listed).files.size)
    }

    @Test fun `a created file is complete and leaves no temporary file behind`() {
        val f = folder()

        assertTrue(f.create("notes.txt", "hello\nworld") is Outcome.Created)

        assertEquals(listOf("notes.txt"), dir(f).list()!!.toList())
        assertEquals("hello\nworld", File(dir(f), "notes.txt").readText())
    }

    @Test fun `a refused create leaves no temporary file behind`() {
        val f = folder()
        assertTrue(f.create("notes.txt", "first") is Outcome.Created)

        refused(f.create("notes.txt", "second"))
        refused(f.create("bad name.txt", "x"))

        assertEquals(listOf("notes.txt"), dir(f).list()!!.toList())
        assertEquals("first", File(dir(f), "notes.txt").readText())
    }

    @Test fun `a leftover temporary file from a crash is hidden and cleaned up on the next create`() {
        val f = folder()
        val root = dir(f)
        assertTrue(root.mkdirs())
        File(root, ".tmp-0123456789abcdef").writeText("half written")

        assertTrue((f.list() as Outcome.Listed).files.isEmpty())
        assertTrue(f.create("notes.txt", "ok") is Outcome.Created)

        assertEquals(listOf("notes.txt"), root.list()!!.toList())
    }

    @Test fun `a temporary file name can never be read or created by name`() {
        val f = folder()
        refused(f.read(".tmp-0123456789abcdef"))
        refused(f.create(".tmp-0123456789abcdef", "x"))
    }

    @Test fun `many threads creating the same name produce exactly one complete file`() {
        val f = folder()
        val results = java.util.Collections.synchronizedList(mutableListOf<Outcome>())

        val threads = (1..8).map { n ->
            Thread { results += f.create("race.txt", "writer-$n".repeat(50)) }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }

        assertEquals(1, results.count { it is Outcome.Created })
        assertEquals(7, results.count { it is Outcome.Refused })
        val text = File(dir(f), "race.txt").readText()
        val n = text.removePrefix("writer-").takeWhile { it.isDigit() }
        assertEquals("writer-$n".repeat(50), text)
        assertEquals(listOf("race.txt"), dir(f).list()!!.toList())
    }

    @Test fun `log names keep valid names and replace anything else with its length`() {
        assertEquals("notes.txt", AgentFolder.logName("notes.txt"))
        assertEquals("", AgentFolder.logName(null))
        assertEquals("", AgentFolder.logName(""))
        assertEquals("(invalid name, 5 characters)", AgentFolder.logName("a/../"))
        assertEquals("(invalid name, 5000 characters)", AgentFolder.logName("a".repeat(5_000)))
        assertEquals("(invalid name, 7 characters)", AgentFolder.logName("a\nb\tc\nd"))
    }
}
