package com.opendroid.ai.core.network

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Fails the build if network code appears outside the locked client, if main code
 * touches the unlocked test client, or if cleartext traffic is permitted.
 */
class NetworkSurfaceGuardTest {
    private val moduleDir: File = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
    private val mainDir = File(moduleDir, "src/main")

    private fun mainSources(): List<File> = mainDir.walkTopDown()
        .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.toList()

    private fun rel(f: File) = f.relativeTo(mainDir).path.replace('\\', '/')

    /** Files allowed to build an HTTP client. */
    private val clientBuilders = setOf(
        "java/com/opendroid/ai/core/network/NetworkLock.kt",
        "java/com/opendroid/ai/di/AppModule.kt"
    )

    /**
     * Temporary exceptions, each removed by the PR named. These files hold local
     * (not internet) sockets or code scheduled for deletion; the network lock and the
     * cleartext ban still apply to anything that goes through OkHttp.
     */
    private val temporaryExceptions = mapOf(
        "java/com/opendroid/ai/core/service/McpServer.kt" to "removed in PR 4",
        "java/com/opendroid/ai/core/service/McpConnectionPool.kt" to "removed in PR 4"
    )

    private val forbidden = listOf(
        "HttpURLConnection", "HttpsURLConnection", "java.net.URL(", ".openConnection(", ".openStream(",
        "import java.net.Socket\n", "ServerSocket", "DatagramSocket", "SSLSocket", "WebView", "DownloadManager",
        "import retrofit2", "import coil", "AsyncImage", "com.google.firebase", "com.google.android.gms.analytics",
        "java.net.http", "OkHttpClient()", "OkHttpClient.Builder("
    )

    @Test fun `no network API is used outside the locked client`() {
        val hits = mutableListOf<String>()
        for (f in mainSources()) {
            val path = rel(f)
            if (path in temporaryExceptions) continue
            val text = f.readText()
            for (token in forbidden) {
                if (token !in text) continue
                val isClientBuilder = token.startsWith("OkHttpClient") && path in clientBuilders
                if (!isClientBuilder) hits += "$path uses $token"
            }
        }
        if (hits.isNotEmpty()) fail("Network code outside the locked client:\n" + hits.joinToString("\n"))
    }

    @Test fun `temporary exceptions still exist so they are not forgotten`() {
        for ((path, why) in temporaryExceptions) {
            assertTrue("$path no longer exists ($why); remove it from the exception list", File(mainDir, path).exists())
        }
    }

    @Test fun `main code never uses the unlocked test client`() {
        val hits = mainSources().filter { f ->
            val t = f.readText()
            "TestHttp" in t || "core.net.TestHttp" in t
        }.map(::rel)
        if (hits.isNotEmpty()) fail("Unlocked test client referenced from main code:\n" + hits.joinToString("\n"))
        val gradle = File(moduleDir, "build.gradle").readText()
        assertTrue("main source set must not include test sources",
            !Regex("""srcDir[^\n]*src/test""").containsMatchIn(gradle))
    }

    @Test fun `every client in main code is built through the lock`() {
        for (path in clientBuilders) {
            val t = File(mainDir, path).readText()
            assertTrue("$path must use NetworkLock", "NetworkLock" in t)
        }
    }

    @Test fun `cleartext traffic is off everywhere`() {
        val config = File(mainDir, "res/xml/network_security_config.xml").readText()
        assertTrue(!config.contains("cleartextTrafficPermitted=\"true\""))
        assertTrue(!config.contains("domain-config"))
        val manifest = File(mainDir, "AndroidManifest.xml").readText()
        assertTrue(!manifest.contains("usesCleartextTraffic=\"true\""))
        assertTrue(manifest.contains("networkSecurityConfig"))
    }

    @Test fun `no analytics or crash-reporting dependency is declared`() {
        val gradle = File(moduleDir, "build.gradle").readText().lowercase()
        for (bad in listOf("firebase", "crashlytics", "analytics", "sentry", "appsflyer", "adjust", "mixpanel", "amplitude", "webkit")) {
            assertTrue("dependency mentioning $bad", !gradle.contains(bad))
        }
    }
}
