package com.opendroid.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * neverAutoApprove flag. After the action cut (plan PR 5) no core action moves money or does
 * irreversible damage, so none is flagged. If one is ever added to the core set that does,
 * it must be flagged and this test updated by a person.
 */
class NeverAutoApproveTest {

    @Test
    fun `no core action is flagged because none moves money or destroys data`() {
        val flagged = ActionSchema.ALL_ACTIONS.filter { it.neverAutoApprove }.map { it.name }
        assertEquals(emptyList<String>(), flagged)
    }

    @Test
    fun `removed money and destructive actions are not in the schema at all`() {
        listOf(
            "PAY_UPI", "ORDER_FOOD", "ORDER_GROCERY", "BOOK_UBER", "BOOK_OLA", "INSTALL_APP",
            "RESTART_DEVICE", "DELETE_FILE", "DELETE_MACRO", "CLEAR_BROWSER_DATA", "LOCK_DOOR"
        ).forEach { assertFalse(it, ActionSchema.isValid(it)) }
    }

    @Test
    fun `lookup helper tolerates unknown actions`() {
        assertFalse(ActionSchema.isNeverAutoApprove("SCROLL"))
        assertFalse(ActionSchema.isNeverAutoApprove("NOT_A_REAL_ACTION"))
    }
}
