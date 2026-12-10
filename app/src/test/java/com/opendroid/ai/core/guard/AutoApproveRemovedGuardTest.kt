package com.opendroid.ai.core.guard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source scans: there is no auto-approve mode of any kind, and the handler code for removed
 * capabilities is gone, not just switched off.
 */
class AutoApproveRemovedGuardTest {

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "app/src/main").isDirectory }
    private val main = File(root, "app/src/main/java").walkTopDown().filter { it.extension == "kt" }.toList()

    private fun filesMatching(regex: Regex) = main.filter { regex.containsMatchIn(it.readText()) }.map { it.name }

    @Test fun `no auto-approve, YOLO or always-allow code exists`() {
        val banned = Regex(
            "YOLO|AutoMode|AutoApprovalPolicy|autoApproved|autoConfirmPlans|grantedActions|grantActions|" +
                "DEFAULT_GRANTS|isGrantable|recordAutoApprovedTrace|neverAutoApprove|auto-approv",
            RegexOption.IGNORE_CASE
        )
        assertEquals(emptyList<String>(), filesMatching(banned))
    }

    @Test fun `the plan approval call takes no grants`() {
        val loop = main.first { it.name == "AgentLoop.kt" }.readText()
        assertTrue(loop.contains("fun approveProposedPlan(context: Context, planId: String)"))
    }

    @Test fun `handlers for removed capabilities do not exist`() {
        val names = main.map { it.name }.toSet()
        val gone = setOf(
            "CalendarActions.kt", "FinanceActions.kt", "FoodShoppingActions.kt", "InformationActions.kt",
            "MacroActions.kt", "MediaActions.kt", "RadioToggleActions.kt", "RoutineActions.kt",
            "SmartHomeActions.kt", "TransportActions.kt", "VisionEngine.kt", "AliasResolver.kt",
            "IntentClassifier.kt", "AutoApprovalPolicy.kt", "AutoMode.kt"
        )
        assertEquals(emptySet<String>(), names.intersect(gone))
    }

    @Test fun `only core actions are implemented in the action classes`() {
        val implemented = main.filter { it.parentFile.name == "actions" }
            .flatMap { Regex("override val name: String = \"([A-Z_]+)\"").findAll(it.readText()).map { m -> m.groupValues[1] }.toList() }
            .toSet()
        assertEquals(emptySet<String>(), implemented - CoreActions.HANDLERS)
    }

    @Test fun `no code path builds an image message for the model`() {
        val banned = Regex("image_url|data:image")
        assertEquals(emptyList<String>(), filesMatching(banned))
    }
}
