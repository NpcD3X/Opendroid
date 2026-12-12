package com.opendroid.ai.core.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two app lists. The expected lists below are typed out a second time on purpose: if
 * someone edits AppPolicy, this test fails until a person edits it here too.
 */
class AppPolicyTest {

    // The owner's 36 apps, exact package names (the Sheets entry once had a trailing space).
    private val ownersApps = listOf(
        "com.afrihost.adslbandwidthmonitor", "com.aurora.store", "com.binance.dev", "ee.mtakso.client",
        "com.brave.browser", "com.openai.chatgpt", "za.co.shoprite.sixty60", "com.anthropic.claude",
        "org.fossify.contacts", "com.discord", "za.co.easyequities.app", "io.ente.auth",
        "org.fossify.filemanager", "org.fossify.gallery", "co.bitx.android.wallet", "org.fossify.messages",
        "com.android.vending", "com.google.android.gms", "fork.risin42.nagramx", "com.streetwriters.notesnook",
        "org.fossify.phone", "com.maxmpz.audioplayer", "com.flashsphere.privatednsqs", "me.proton.android.drive",
        "ch.protonmail.android", "proton.android.pass", "com.debank.rabbymobile",
        "com.google.android.apps.docs.editors.sheets", "org.thoughtcrime.securesms",
        "com.github.catfriend1.syncthingfork", "fi.android.takealot", "net.thunderbird.android",
        "com.ubercab", "com.whatsapp", "com.android.documentsui", "com.android.settings"
    )

    private val systemScreens = listOf(
        "com.android.permissioncontroller", "com.android.packageinstaller",
        "com.google.android.packageinstaller", "com.google.android.documentsui",
        "com.android.systemui", "com.google.android.inputmethod.latin",
        "com.huawei.android.launcher", "com.android.launcher3",
        "com.huawei.hmos.files", "com.huawei.filemanager", "com.huawei.hidisk"
    )

    private val ownPackages = listOf("com.npcd3x.opendroid", "com.opendroid.aiagent", "com.opendroid.ai")

    @Test fun `allow-list is exactly Firefox`() {
        assertEquals(setOf("org.mozilla.firefox"), AppPolicy.ALLOW_LIST)
    }

    @Test fun `owner has 36 apps in the test list`() {
        assertEquals(36, ownersApps.size)
        assertEquals(36, ownersApps.toSet().size)
    }

    @Test fun `never-list holds every one of the owner's apps`() {
        ownersApps.forEach { assertTrue("missing from never-list: $it", it in AppPolicy.NEVER_LIST) }
    }

    @Test fun `never-list holds the system screens and this app`() {
        (systemScreens + ownPackages).forEach { assertTrue("missing from never-list: $it", it in AppPolicy.NEVER_LIST) }
    }

    @Test fun `never-list holds nothing else`() {
        assertEquals((ownersApps + systemScreens + ownPackages).toSet(), AppPolicy.NEVER_LIST)
    }

    @Test fun `no package is on both lists`() {
        assertEquals(emptySet<String>(), AppPolicy.ALLOW_LIST.intersect(AppPolicy.NEVER_LIST))
    }

    @Test fun `no never-list entry has stray whitespace`() {
        AppPolicy.NEVER_LIST.forEach { assertEquals(it, it.trim()) }
    }

    @Test fun `Claude X stays off the allow-list`() {
        assertFalse(AppPolicy.isAllowed("com.anthropic.claude"))
    }

    @Test fun `Firefox is allowed`() {
        assertTrue(AppPolicy.isAllowed("org.mozilla.firefox"))
    }

    @Test fun `every never-list package is refused`() {
        AppPolicy.NEVER_LIST.forEach { assertFalse(it, AppPolicy.isAllowed(it)) }
    }

    @Test fun `unknown, blank and missing packages are refused by default`() {
        listOf("com.example.unknown", "", "   ", "org.mozilla.firefox.evil", "org.mozilla", "ORG.MOZILLA.FIREFOX")
            .forEach { assertFalse("'$it'", AppPolicy.isAllowed(it)) }
        assertFalse(AppPolicy.isAllowed(null))
    }

    @Test fun `the never-list wins even if a package were on both lists`() {
        // isAllowed checks the never-list first, so it does not depend on the overlap test.
        val source = java.io.File(
            listOf(java.io.File("."), java.io.File("app")).first { java.io.File(it, "src/main").isDirectory },
            "src/main/java/com/opendroid/ai/core/guard/AppPolicy.kt"
        ).readText()
        assertTrue(source.indexOf("pkg in NEVER_LIST") in 0 until source.indexOf("pkg in ALLOW_LIST"))
    }
}
