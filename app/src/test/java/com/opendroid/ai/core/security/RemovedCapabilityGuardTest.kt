package com.opendroid.ai.core.security

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Fails the build if shell, root, ADB, Shizuku, a socket server, or the removed phone
 * features (SMS, calls, contacts, microphone, location, notification reading, boot start)
 * come back into the app. Scans every main source, resource, manifest and Gradle file,
 * comments included, so a removed feature cannot return behind a comment or a rename.
 */
class RemovedCapabilityGuardTest {
    private val moduleDir: File = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
    private val mainDir = File(moduleDir, "src/main")

    private fun scanned(): List<File> {
        val files = mainDir.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java", "xml", "pro") }.toList()
        return files + File(moduleDir, "build.gradle") + File(moduleDir, "proguard-rules.pro")
    }

    private fun rel(f: File) = f.relativeTo(moduleDir).path.replace('\\', '/')

    private fun assertNone(title: String, patterns: List<Regex>) {
        val hits = mutableListOf<String>()
        for (f in scanned().filter { it.exists() }) {
            val text = f.readText()
            for (p in patterns) {
                val m = p.find(text) ?: continue
                hits += "${rel(f)}: ${m.value.trim()}"
            }
        }
        if (hits.isNotEmpty()) fail("$title:\n" + hits.joinToString("\n"))
    }

    @Test fun `no Shizuku code or dependency`() = assertNone(
        "Shizuku found",
        listOf(Regex("shizuku", RegexOption.IGNORE_CASE), Regex("\\brikka\\b", RegexOption.IGNORE_CASE))
    )

    @Test fun `no process execution`() = assertNone(
        "Process execution found",
        listOf(
            Regex("""Runtime\s*\.\s*getRuntime\s*\(\s*\)\s*\.\s*exec"""),
            Regex("""\bRuntime\s*\.\s*exec\b"""),
            Regex("""\bProcessBuilder\b"""),
            Regex("""\bProcess\s*\.\s*start\b"""),
            Regex("""\.\s*exec\s*\(""")
        )
    )

    @Test fun `no root or su`() = assertNone(
        "Root or su found",
        listOf(
            Regex("""["']su["']"""),
            Regex("""/su\b"""),
            Regex("""\bsu\s+-c\b"""),
            Regex("""libsu|topjohnwu|RootShell|\bisRooted\b""", RegexOption.IGNORE_CASE),
            Regex("""\bMagisk\b""", RegexOption.IGNORE_CASE)
        )
    )

    @Test fun `no ADB code`() = assertNone(
        "ADB code found",
        listOf(
            Regex("""\badb\b""", RegexOption.IGNORE_CASE),
            Regex("""\badbd\b""", RegexOption.IGNORE_CASE),
            Regex("""ADB_ENABLED|ADB_WIFI_ENABLED|WRITE_SECURE_SETTINGS""")
        )
    )

    @Test fun `no socket server or embedded web server`() = assertNone(
        "Socket server found",
        listOf(
            Regex("""\bServerSocket\b|\bServerSocketChannel\b|\bLocalServerSocket\b|\bSSLServerSocket\b"""),
            Regex("""NanoHTTPD|io\.ktor\.server|com\.sun\.net\.httpserver|\bHttpServer\b|embeddedServer""")
        )
    )

    @Test fun `manifest declares no removed capability`() {
        val manifest = File(mainDir, "AndroidManifest.xml").readText()
        val forbiddenPermissions = listOf(
            "RECORD_AUDIO", "READ_CONTACTS", "WRITE_CONTACTS", "CALL_PHONE", "READ_PHONE_STATE",
            "SEND_SMS", "READ_SMS", "RECEIVE_SMS", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION",
            "ACCESS_BACKGROUND_LOCATION", "RECEIVE_BOOT_COMPLETED", "SYSTEM_ALERT_WINDOW",
            "FOREGROUND_SERVICE_MICROPHONE", "FOREGROUND_SERVICE_DATA_SYNC", "moe.shizuku.manager.permission.API_V23",
            "WRITE_SECURE_SETTINGS", "BIND_NOTIFICATION_LISTENER_SERVICE"
        )
        for (p in forbiddenPermissions) {
            assertTrue("manifest declares $p", !manifest.contains(p))
        }
        assertTrue("a boot receiver is declared", !manifest.contains("BOOT_COMPLETED"))
        assertTrue("a notification listener is declared", !manifest.contains("NotificationListenerService"))
        assertTrue("a content provider is declared", !Regex("<provider\\b").containsMatchIn(manifest))
        assertTrue("a broadcast receiver is declared", !Regex("<receiver\\b").containsMatchIn(manifest))
        assertTrue("the keep-alive service must not use the microphone type", !manifest.contains("microphone"))
    }

    @Test fun `only the accessibility service and the keep-alive service are declared`() {
        val manifest = File(mainDir, "AndroidManifest.xml").readText()
        val services = Regex("""<service[^>]*android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        assertTrue(
            "unexpected services: $services",
            services == setOf(".core.service.OpenDroidService", ".accessibility.OpenDroidAccessibilityService")
        )
    }
}
