package com.opendroid.ai.core.guard

import com.opendroid.ai.core.network.NetworkLock
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Security-surface tripwires. Each expected value is written out on purpose: changing the
 * manifest permissions, network hosts, dependency list or app lists must update this test in
 * the same commit, so a change can never slip through unreviewed.
 */
class SecuritySurfaceTripwireTest {

    private val moduleDir: File = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
    private val mainDir = File(moduleDir, "src/main")

    @Test fun `manifest permission set is exact`() {
        val manifest = File(mainDir, "AndroidManifest.xml").readText()
        val permissions = Regex("""<uses-permission\s+android:name="([^"]+)"""")
            .findAll(manifest)
            .map { it.groupValues[1] }
            .toSet()

        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
                "android.permission.USE_BIOMETRIC",
                "android.permission.POST_NOTIFICATIONS",
                "android.permission.BIND_ACCESSIBILITY_SERVICE",
            ),
            permissions
        )
    }

    @Test fun `only Firefox is queried and no all-packages permission exists`() {
        val manifest = File(mainDir, "AndroidManifest.xml").readText()

        assertTrue(manifest.contains("""<package android:name="org.mozilla.firefox" />"""))
        assertTrue(
            Regex("""<uses-permission[^>]*QUERY_ALL_PACKAGES""").findAll(manifest).none()
        )
    }

    @Test fun `allowed network hosts are exact`() {
        assertEquals(setOf("openrouter.ai"), NetworkLock.ALLOWED_HOSTS)

        val config = File(mainDir, "res/xml/network_security_config.xml").readText()
        assertTrue(config.contains("""cleartextTrafficPermitted="false""""))
        assertTrue(config.contains("openrouter.ai"))
        assertTrue(NetworkLock.isAllowed("https", "openrouter.ai"))
        assertTrue(!NetworkLock.isAllowed("http", "openrouter.ai"))
        assertTrue(!NetworkLock.isAllowed("https", "example.com"))
    }

    @Test fun `dependency list is exact`() {
        val build = File(File("."), "app/build.gradle")
            .takeIf { it.isFile }
            ?: File(moduleDir, "build.gradle")
        val regex = Regex("""^\s*(implementation|testImplementation|androidTestImplementation|debugImplementation|ksp|annotationProcessor)\s+(?:platform\()?'([^']+)'""", RegexOption.MULTILINE)
        val actual = regex.findAll(build.readText())
            .map { "${it.groupValues[1]}|${it.groupValues[2]}" }
            .toSet()

        val expected = setOf(
            "androidTestImplementation|androidx.compose.ui:ui-test-junit4",
            "androidTestImplementation|androidx.compose:compose-bom:2026.06.01",
            "androidTestImplementation|androidx.test.espresso:espresso-core:3.5.1",
            "androidTestImplementation|androidx.test.ext:junit:1.1.5",
            "androidTestImplementation|androidx.test:core:1.6.1",
            "debugImplementation|androidx.compose.ui:ui-test-manifest",
            "debugImplementation|androidx.compose.ui:ui-tooling",
            "implementation|androidx.activity:activity-compose:1.13.0",
            "implementation|androidx.compose.material3:material3",
            "implementation|androidx.compose.material:material-icons-extended",
            "implementation|androidx.compose.ui:ui",
            "implementation|androidx.compose.ui:ui-graphics",
            "implementation|androidx.compose.ui:ui-tooling-preview",
            "implementation|androidx.compose:compose-bom:2026.06.01",
            "implementation|androidx.core:core-ktx:1.18.0",
            "implementation|androidx.datastore:datastore-preferences:1.1.1",
            "implementation|androidx.documentfile:documentfile:1.0.1",
            "implementation|androidx.hilt:hilt-navigation-compose:1.1.0",
            "implementation|androidx.lifecycle:lifecycle-runtime-ktx:2.8.7",
            "implementation|androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7",
            "implementation|androidx.navigation:navigation-compose:2.9.8",
            "implementation|androidx.room:room-ktx:2.8.4",
            "implementation|androidx.room:room-runtime:2.8.4",
            "implementation|androidx.work:work-runtime-ktx:2.11.2",
            "implementation|com.google.code.gson:gson:2.11.0",
            "implementation|com.google.dagger:hilt-android:2.60.1",
            "implementation|com.google.guava:guava:33.4.8-jre",
            "implementation|com.squareup.okhttp3:logging-interceptor",
            "implementation|com.squareup.okhttp3:okhttp",
            "implementation|com.squareup.okhttp3:okhttp-bom:5.4.0",
            "implementation|org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1",
            "ksp|androidx.room:room-compiler:2.8.4",
            "ksp|com.google.dagger:hilt-compiler:2.60.1",
            "testImplementation|androidx.compose.ui:ui-test-junit4",
            "testImplementation|androidx.compose:compose-bom:2026.06.01",
            "testImplementation|androidx.navigation:navigation-testing:2.9.8",
            "testImplementation|androidx.room:room-testing:2.8.4",
            "testImplementation|androidx.test:core:1.6.1",
            "testImplementation|com.squareup.okhttp3:mockwebserver3",
            "testImplementation|com.squareup.okhttp3:okhttp-bom:5.4.0",
            "testImplementation|com.squareup.okhttp3:okhttp-tls",
            "testImplementation|junit:junit:4.13.2",
            "testImplementation|org.robolectric:robolectric:4.16.1",
        )

        assertEquals(expected, actual)
    }

    @Test fun `allow-list is exactly Firefox`() {
        assertEquals(setOf("org.mozilla.firefox"), AppPolicy.ALLOW_LIST)
    }

    @Test fun `never-list changes only with this test updated`() {
        // Size and SHA-256 of the sorted list. Update both numbers on purpose.
        assertEquals(50, AppPolicy.NEVER_LIST.size)
        assertEquals(
            "84a74087cfc4897a103b83643c8a571a220ba67087708f6ecf6975494033aaa0",
            sha256(AppPolicy.NEVER_LIST.sorted().joinToString("\n"))
        )
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
