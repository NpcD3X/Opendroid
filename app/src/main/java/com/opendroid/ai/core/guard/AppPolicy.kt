package com.opendroid.ai.core.guard

/**
 * Which apps the agent may touch. Default-deny: a package is allowed only if it is on
 * [ALLOW_LIST]. The [NEVER_LIST] is a second, independent fence: a package on it is
 * refused even if somebody later adds it to the allow-list by mistake (a unit test also
 * fails the build if the two lists ever overlap).
 *
 * Both lists are compiled in. Nothing in the app (settings, the model, a chat message,
 * a file) can add to them; the allow-list changes only through a pull request the owner
 * approves.
 *
 * Matching is by exact package name only. A signing-certificate fingerprint field is
 * reserved in the design (see docs/AUDIT-NOTES.md) but nothing is built or checked yet.
 */
object AppPolicy {

    /** The only app the agent may read or act in. */
    val ALLOW_LIST: Set<String> = setOf("org.mozilla.firefox")

    /** Apps the owner uses for money, messages, passwords, files and settings: never touched. */
    val NEVER_LIST: Set<String> = listOf(
        "com.afrihost.adslbandwidthmonitor",
        "com.aurora.store",
        "com.binance.dev",
        "ee.mtakso.client",
        "com.brave.browser",
        "com.openai.chatgpt",
        "za.co.shoprite.sixty60",
        "com.anthropic.claude",
        "org.fossify.contacts",
        "com.discord",
        "za.co.easyequities.app",
        "io.ente.auth",
        "org.fossify.filemanager",
        "org.fossify.gallery",
        "co.bitx.android.wallet",
        "org.fossify.messages",
        "com.android.vending",
        "com.google.android.gms",
        "fork.risin42.nagramx",
        "com.streetwriters.notesnook",
        "org.fossify.phone",
        "com.maxmpz.audioplayer",
        "com.flashsphere.privatednsqs",
        "me.proton.android.drive",
        "ch.protonmail.android",
        "proton.android.pass",
        "com.debank.rabbymobile",
        "com.google.android.apps.docs.editors.sheets",
        "org.thoughtcrime.securesms",
        "com.github.catfriend1.syncthingfork",
        "fi.android.takealot",
        "net.thunderbird.android",
        "com.ubercab",
        "com.whatsapp",
        "com.android.documentsui",
        "com.android.settings",
        // System screens that grant permissions, install apps, share, type or launch things.
        "com.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.google.android.documentsui",
        "com.android.systemui",
        "com.google.android.inputmethod.latin",
        "com.huawei.android.launcher",
        "com.android.launcher3",
        // Huawei file managers (EMUI Files, HarmonyOS Files). Names not all confirmed on a
        // device; an extra name on a never-list is harmless.
        "com.huawei.hmos.files",
        "com.huawei.filemanager",
        "com.huawei.hidisk",
        // This app itself: the new install id, the old ids and the namespace.
        "com.npcd3x.opendroid",
        "com.opendroid.aiagent",
        "com.opendroid.ai"
    ).map { it.trim() }.toSet()

    /** True only for a non-blank, exactly matching allow-listed package that is not on the never-list. */
    fun isAllowed(packageName: CharSequence?): Boolean {
        val pkg = packageName?.toString()?.trim().orEmpty()
        if (pkg.isEmpty()) return false
        if (pkg in NEVER_LIST) return false
        return pkg in ALLOW_LIST
    }

    fun isNever(packageName: CharSequence?): Boolean =
        packageName?.toString()?.trim() in NEVER_LIST
}
