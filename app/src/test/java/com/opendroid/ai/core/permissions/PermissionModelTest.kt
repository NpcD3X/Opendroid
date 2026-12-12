package com.opendroid.ai.core.permissions

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionModelTest {
    private val SDKS = listOf(26, 29, 30, 32, 33, 35)
    private val NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"

    // The summary text only counts strings, so its branches are exercised with a
    // synthetic 13-permission batch (the size the old screen had) to keep the
    // declined/blocked/granted combinations covered now that the real list is short.
    private val BATCH = (1..13).map { "test.permission.P$it" }

    private fun snapshot(
        sdkInt: Int = 35,
        granted: Set<String> = emptySet(),
        asked: Set<String> = emptySet(),
        rationale: Map<String, Boolean?> = emptyMap(),
        manualHeld: Set<PermissionCardId> = emptySet(),
        grantAll: GrantAllState = GrantAllState.Idle,
        appInfoOffered: Set<PermissionCardId> = emptySet(),
    ) = PermissionsSnapshot(
        sdkInt = sdkInt,
        granted = granted,
        asked = asked,
        rationale = rationale,
        manualHeld = manualHeld,
        grantAll = grantAll,
        appInfoOffered = appInfoOffered,
    )

    @Test
    fun `the screen lists only notifications and accessibility`() {
        assertEquals(
            listOf(PermissionCardId.NOTIFICATIONS, PermissionCardId.ACCESSIBILITY),
            PermissionCardId.entries.toList(),
        )
    }

    @Test
    fun `every runtime permission on a card is declared in the manifest`() {
        val manifest = manifestText()
        SDKS.forEach { sdkInt ->
            allRuntimePermissions(sdkInt).forEach { permission ->
                assertTrue(
                    "$permission is requested on screen but not declared in the manifest",
                    "android:name=\"$permission\"" in manifest,
                )
            }
        }
    }

    @Test
    fun `permissions of removed cards are neither declared nor requested`() {
        val removed = listOf(
            "android.permission.RECORD_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.SEND_SMS",
            "android.permission.CALL_PHONE",
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.READ_PHONE_STATE",
            "android.permission.READ_CONTACTS",
            "android.permission.WRITE_CONTACTS",
            "android.permission.READ_CALENDAR",
            "android.permission.CAMERA",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.WRITE_SETTINGS",
        )
        val manifest = manifestText()
        removed.forEach { permission ->
            assertFalse("$permission must not be declared", "android:name=\"$permission\"" in manifest)
            SDKS.forEach { sdkInt ->
                assertFalse("$permission SDK $sdkInt", permission in allRuntimePermissions(sdkInt))
            }
        }
    }

    @Test
    fun `visible cards below API 33 omit notifications`() {
        listOf(26, 29, 30, 32).forEach { sdkInt ->
            assertEquals("SDK $sdkInt", listOf(PermissionCardId.ACCESSIBILITY), visibleCards(sdkInt))
        }
    }

    @Test
    fun `visible cards at API 33 and above include both cards in order`() {
        listOf(33, 35).forEach { sdkInt ->
            assertEquals(
                "SDK $sdkInt",
                listOf(PermissionCardId.NOTIFICATIONS, PermissionCardId.ACCESSIBILITY),
                visibleCards(sdkInt),
            )
        }
    }

    @Test
    fun `notifications route changes exactly at API 33`() {
        listOf(26, 29, 30, 32).forEach { sdkInt ->
            assertTrue(
                "SDK $sdkInt",
                runtimePermissions(PermissionCardId.NOTIFICATIONS, sdkInt).isEmpty(),
            )
        }
        listOf(33, 35).forEach { sdkInt ->
            assertEquals(
                "SDK $sdkInt",
                listOf(NOTIFICATIONS),
                runtimePermissions(PermissionCardId.NOTIFICATIONS, sdkInt),
            )
        }
    }

    @Test
    fun `accessibility always uses an explicit settings route`() {
        SDKS.forEach { sdkInt ->
            assertTrue(
                "accessibility SDK $sdkInt",
                runtimePermissions(PermissionCardId.ACCESSIBILITY, sdkInt).isEmpty(),
            )
        }
    }

    @Test
    fun `empty runtime set on a visible card identifies only an intent route`() {
        SDKS.forEach { sdkInt ->
            val actual = visibleCards(sdkInt).filter { card ->
                runtimePermissions(card, sdkInt).isEmpty()
            }

            assertEquals("SDK $sdkInt", listOf(PermissionCardId.ACCESSIBILITY), actual)
        }
    }

    @Test
    fun `ordered runtime union is the empty-grant request plan without duplicates`() {
        SDKS.forEach { sdkInt ->
            val union = allRuntimePermissions(sdkInt)

            assertEquals("SDK $sdkInt plan", union, requestPlan(emptySet(), sdkInt))
            assertEquals("SDK $sdkInt unique", union.size, union.toSet().size)
        }
    }

    @Test
    fun `fresh request plan is empty below API 33 and only notifications above`() {
        listOf(26, 29, 30, 32).forEach { sdkInt ->
            assertTrue("SDK $sdkInt", requestPlan(emptySet(), sdkInt).isEmpty())
        }
        listOf(33, 35).forEach { sdkInt ->
            assertEquals("SDK $sdkInt", listOf(NOTIFICATIONS), requestPlan(emptySet(), sdkInt))
        }
    }

    @Test
    fun `granted permission is subtracted from the request plan`() {
        assertTrue(requestPlan(setOf(NOTIFICATIONS), 35).isEmpty())
        assertEquals(
            listOf(NOTIFICATIONS),
            requestPlan(setOf("android.permission.CAMERA"), 35),
        )
    }

    @Test
    fun `everything held produces no runtime request`() {
        SDKS.forEach { sdkInt ->
            assertTrue(
                "SDK $sdkInt",
                requestPlan(allRuntimePermissions(sdkInt).toSet(), sdkInt).isEmpty(),
            )
        }
    }

    @Test
    fun `unknown granted strings do not change the request plan`() {
        SDKS.forEach { sdkInt ->
            assertEquals(
                "SDK $sdkInt",
                requestPlan(emptySet(), sdkInt),
                requestPlan(setOf("com.example.permission.UNKNOWN"), sdkInt),
            )
        }
    }

    @Test
    fun `manual routes never enter the runtime request plan`() {
        listOf(30, 32, 33, 35).forEach { sdkInt ->
            val plan = requestPlan(emptySet(), sdkInt)

            assertTrue(runtimePermissions(PermissionCardId.ACCESSIBILITY, sdkInt).isEmpty())
            assertFalse("SDK $sdkInt has no all-files pseudo-permission", "android.permission.MANAGE_EXTERNAL_STORAGE" in plan)
            assertFalse("SDK $sdkInt has no write-settings pseudo-permission", "android.permission.WRITE_SETTINGS" in plan)
            assertFalse("SDK $sdkInt has no accessibility pseudo-permission", "android.permission.BIND_ACCESSIBILITY_SERVICE" in plan)
        }
    }

    @Test
    fun `single-card plan requests only a missing notifications permission`() {
        assertEquals(
            listOf(NOTIFICATIONS),
            requestPlan(granted = emptySet(), sdkInt = 35, card = PermissionCardId.NOTIFICATIONS),
        )
        assertTrue(
            requestPlan(
                granted = setOf(NOTIFICATIONS),
                sdkInt = 35,
                card = PermissionCardId.NOTIFICATIONS,
            ).isEmpty(),
        )
        assertTrue(requestPlan(emptySet(), 32, PermissionCardId.NOTIFICATIONS).isEmpty())
    }

    @Test
    fun `single-card plan is empty for the manual card`() {
        assertTrue(requestPlan(emptySet(), 35, PermissionCardId.ACCESSIBILITY).isEmpty())
    }

    @Test
    fun `forbidden and unused permissions are excluded at every SDK`() {
        val forbidden = setOf(
            "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.READ_CALL_LOG",
            "android.permission.WRITE_CALENDAR",
        )

        SDKS.forEach { sdkInt ->
            assertTrue(
                "SDK $sdkInt",
                allRuntimePermissions(sdkInt).none { permission -> permission in forbidden },
            )
        }
    }

    @Test
    fun `runtime card status distinguishes missing and granted`() {
        assertEquals(
            CardStatus.MISSING,
            cardStatus(PermissionCardId.NOTIFICATIONS, emptySet(), 35, manualHeld = true),
        )
        assertEquals(
            CardStatus.GRANTED,
            cardStatus(PermissionCardId.NOTIFICATIONS, setOf(NOTIFICATIONS), 35, manualHeld = false),
        )
    }

    @Test
    fun `manual card status has no partial branch`() {
        assertEquals(
            CardStatus.MANUAL_PENDING,
            cardStatus(
                PermissionCardId.ACCESSIBILITY,
                setOf(NOTIFICATIONS),
                35,
                manualHeld = false,
            ),
        )
        assertEquals(
            CardStatus.MANUAL_GRANTED,
            cardStatus(PermissionCardId.ACCESSIBILITY, emptySet(), 35, manualHeld = true),
        )
    }

    @Test
    fun `hidden notifications status is total and vacuously granted`() {
        assertEquals(
            CardStatus.GRANTED,
            cardStatus(PermissionCardId.NOTIFICATIONS, emptySet(), 32, manualHeld = false),
        )
        assertEquals(
            CardStatus.GRANTED,
            cardStatus(PermissionCardId.NOTIFICATIONS, emptySet(), 32, manualHeld = true),
        )
    }

    @Test
    fun `blocked classification follows granted asked and rationale facts`() {
        val permission = "android.permission.CAMERA"

        assertFalse(isBlocked(permission, granted = true, asked = true, showRationale = false))
        assertFalse(isBlocked(permission, granted = false, asked = false, showRationale = false))
        assertFalse(isBlocked(permission, granted = false, asked = true, showRationale = true))
        assertTrue(isBlocked(permission, granted = false, asked = true, showRationale = false))
        assertTrue(isBlocked(permission, granted = false, asked = true, showRationale = null))
        assertFalse(isBlocked(permission, granted = false, asked = false, showRationale = null))
    }

    @Test
    fun `grant-all button starts enabled with an exact missing-count summary`() {
        val snapshot = snapshot()

        assertEquals(
            GrantAllButtonPresentation(
                state = GrantAllButtonState.RequestAll,
                label = "Grant all permissions",
                enabled = true,
            ),
            grantAllButton(snapshot),
        )
        assertEquals(
            "1 runtime permission still needed. Android asks for them in one dialog.",
            summaryLine(snapshot),
        )
    }

    @Test
    fun `grant-all button is disabled while the opaque Android batch is in flight`() {
        val presentation = grantAllButton(
            snapshot(grantAll = GrantAllState.InFlight),
        )

        assertEquals(GrantAllButtonState.InFlight, presentation.state)
        assertEquals("Requesting…", presentation.label)
        assertFalse(presentation.enabled)
    }

    @Test
    fun `grant-all button reports completion and prevents an empty launch`() {
        val presentation = grantAllButton(
            snapshot(granted = allRuntimePermissions(35).toSet()),
        )

        assertEquals(GrantAllButtonState.Complete, presentation.state)
        assertEquals("All runtime permissions granted", presentation.label)
        assertFalse(presentation.enabled)
    }

    @Test
    fun `returned batch with an askable gap offers grant remaining`() {
        val permissions = allRuntimePermissions(35)
        val presentation = grantAllButton(
            snapshot(
                granted = emptySet(),
                asked = permissions.toSet(),
                rationale = permissions.associateWith { true },
                grantAll = GrantAllState.Returned(permissions.toSet()),
            ),
        )

        assertEquals(GrantAllButtonState.RequestRemaining, presentation.state)
        assertEquals("Grant remaining permissions", presentation.label)
        assertTrue(presentation.enabled)
    }

    @Test
    fun `all-blocked grant-all state is reachable only after a returned batch`() {
        val permissions = allRuntimePermissions(35)
        val facts = snapshot(
            asked = permissions.toSet(),
            rationale = permissions.associateWith { false },
        )

        assertEquals(GrantAllButtonState.RequestAll, grantAllButton(facts).state)

        val returnedPresentation = grantAllButton(
            facts.copy(grantAll = GrantAllState.Returned(permissions.toSet())),
        )
        assertEquals(GrantAllButtonState.AllBlocked, returnedPresentation.state)
        assertEquals("Blocked → use App info below", returnedPresentation.label)
        assertFalse(returnedPresentation.enabled)
    }

    @Test
    fun `returned summary reports a completely granted batch`() {
        val permissions = BATCH.toSet()

        assertEquals(
            "All 13 permissions granted.",
            summaryLine(
                snapshot(
                    granted = permissions,
                    asked = permissions,
                    grantAll = GrantAllState.Returned(permissions),
                ),
            ),
        )
    }

    @Test
    fun `returned summary uses the singular for one granted permission`() {
        val permissions = allRuntimePermissions(35).toSet()

        assertEquals(
            "All 1 permission granted.",
            summaryLine(
                snapshot(
                    granted = permissions,
                    asked = permissions,
                    grantAll = GrantAllState.Returned(permissions),
                ),
            ),
        )
    }

    @Test
    fun `returned summary reports ordinary declines without claiming blocks`() {
        val granted = BATCH.take(8).toSet()
        val declined = BATCH.drop(8)

        assertEquals(
            "8 of 13 granted. 5 declined → tap Grant on a card to ask again.",
            summaryLine(
                snapshot(
                    granted = granted,
                    asked = BATCH.toSet(),
                    rationale = declined.associateWith { true },
                    grantAll = GrantAllState.Returned(BATCH.toSet()),
                ),
            ),
        )
    }

    @Test
    fun `returned summary reports a completely blocked batch`() {
        val snapshot = snapshot(
            asked = BATCH.toSet(),
            rationale = BATCH.associateWith { false },
            grantAll = GrantAllState.Returned(BATCH.toSet()),
        )
        assertEquals(
            "None granted. 13 blocked in system settings → use App info below.",
            summaryLine(snapshot),
        )
        assertTrue(summaryHasBlocked(snapshot))
    }

    @Test
    fun `returned summary separates declined and blocked counts`() {
        val granted = BATCH.take(8).toSet()
        val declined = BATCH[8]
        val blocked = BATCH.drop(9)

        val snapshot = snapshot(
            granted = granted,
            asked = BATCH.toSet(),
            rationale = mapOf(declined to true) + blocked.associateWith { false },
            grantAll = GrantAllState.Returned(BATCH.toSet()),
        )
        assertEquals(
            "8 of 13 granted. 1 declined, 4 blocked → use App info below.",
            summaryLine(snapshot),
        )
        assertTrue(summaryHasBlocked(snapshot))
    }

    @Test
    fun `summary counts recompute from live facts after an App Info return`() {
        val firstEight = BATCH.take(8).toSet()
        val declined = BATCH[8]
        val blocked = BATCH.drop(9)
        val base = snapshot(
            granted = firstEight,
            asked = BATCH.toSet(),
            rationale = mapOf(declined to true) + blocked.associateWith { false },
            grantAll = GrantAllState.Returned(BATCH.toSet()),
        )

        assertEquals(
            "10 of 13 granted. 1 declined, 2 blocked → use App info below.",
            summaryLine(base.copy(granted = firstEight + blocked.take(2))),
        )
    }

    @Test
    fun `runtime card presentation covers granted and ordinary decline`() {
        val granted = snapshot(granted = setOf(NOTIFICATIONS))
        assertEquals("Granted", cardButtonLabel(PermissionCardId.NOTIFICATIONS, granted))
        assertEquals("Granted.", cardStatusLine(PermissionCardId.NOTIFICATIONS, granted))
        assertFalse(cardActionEnabled(PermissionCardId.NOTIFICATIONS, granted))

        val denied = snapshot(
            asked = setOf(NOTIFICATIONS),
            rationale = mapOf(NOTIFICATIONS to true),
        )
        assertEquals("Grant", cardButtonLabel(PermissionCardId.NOTIFICATIONS, denied))
        assertEquals(
            "Declined. Tap Grant to ask again.",
            cardStatusLine(PermissionCardId.NOTIFICATIONS, denied),
        )
        assertTrue(cardActionEnabled(PermissionCardId.NOTIFICATIONS, denied))
    }

    @Test
    fun `predicted block remains a neutral retry before App Info is earned`() {
        val predicted = snapshot(
            asked = setOf(NOTIFICATIONS),
            rationale = mapOf(NOTIFICATIONS to false),
        )

        assertEquals("Grant", cardButtonLabel(PermissionCardId.NOTIFICATIONS, predicted))
        assertEquals("Blocked in system settings.", cardStatusLine(PermissionCardId.NOTIFICATIONS, predicted))
        assertFalse(cardStatusHasError(PermissionCardId.NOTIFICATIONS, predicted))
    }

    @Test
    fun `observed blocked card presents an explicit App Info fallback`() {
        val observed = snapshot(
            asked = setOf(NOTIFICATIONS),
            rationale = mapOf(NOTIFICATIONS to false),
            appInfoOffered = setOf(PermissionCardId.NOTIFICATIONS),
        )

        assertEquals("App info", cardButtonLabel(PermissionCardId.NOTIFICATIONS, observed))
        assertEquals(
            "Android won't ask again. Open app settings, then Permissions → Notifications.",
            cardStatusLine(PermissionCardId.NOTIFICATIONS, observed),
        )
        assertTrue(cardActionEnabled(PermissionCardId.NOTIFICATIONS, observed))
        assertTrue(cardStatusHasError(PermissionCardId.NOTIFICATIONS, observed))
    }

    @Test
    fun `manual card presentation requires an explicit settings trip and disables held actions`() {
        val pending = snapshot()
        assertEquals("Open Settings", cardButtonLabel(PermissionCardId.ACCESSIBILITY, pending))
        assertEquals(
            "Android requires this to be switched on in Settings.",
            cardStatusLine(PermissionCardId.ACCESSIBILITY, pending),
        )
        assertTrue(cardActionEnabled(PermissionCardId.ACCESSIBILITY, pending))

        val held = snapshot(manualHeld = setOf(PermissionCardId.ACCESSIBILITY))
        assertEquals("Enabled", cardButtonLabel(PermissionCardId.ACCESSIBILITY, held))
        assertEquals(
            "Enabled in system Settings.",
            cardStatusLine(PermissionCardId.ACCESSIBILITY, held),
        )
        assertFalse(cardActionEnabled(PermissionCardId.ACCESSIBILITY, held))
    }

    @Test
    fun `all-visible-requirements derivation includes the manual card`() {
        val runtimeGranted = allRuntimePermissions(35).toSet()

        assertFalse(allVisibleRequirementsHeld(snapshot(granted = runtimeGranted)))
        assertTrue(
            allVisibleRequirementsHeld(
                snapshot(
                    granted = runtimeGranted,
                    manualHeld = setOf(PermissionCardId.ACCESSIBILITY),
                ),
            ),
        )
        assertFalse(
            allVisibleRequirementsHeld(
                snapshot(manualHeld = setOf(PermissionCardId.ACCESSIBILITY)),
            ),
        )
    }

    private fun manifestText(): String {
        val file = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
            .map(::File)
            .first { it.exists() }
        return file.readText()
    }
}
