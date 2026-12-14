package com.opendroid.ai.accessibility

import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Firefox's bar in each state, built from fake nodes. The ids are guesses; no phone has confirmed them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AddressBarTest {

    private val traversal = AccessibilityNodeTraversal()
    private val root: AccessibilityNodeInfo = AccessibilityNodeInfo.obtain()
    private val written = mutableListOf<String>()
    private val clicks = mutableListOf<String>()

    private fun node(name: String, configure: AccessibilityNodeInfo.() -> Unit): AccessibilityNodeInfo {
        val n = AccessibilityNodeInfo.obtain()
        shadowOf(n).setOnPerformActionListener { action, args ->
            when (action) {
                AccessibilityNodeInfo.ACTION_SET_TEXT -> written += args!!.getCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE
                ).toString()
                AccessibilityNodeInfo.ACTION_CLICK -> clicks += name
            }
            true
        }
        n.configure()
        shadowOf(root).addChild(n)
        return n
    }

    private fun urlBar() = node("url") {
        viewIdResourceName = AccessibilityNodeTraversal.FirefoxBar.URL_ID
        isClickable = true
        text = "https://example.org/results?q=cats"
    }

    private fun editBar(focused: Boolean = true) = node("edit") {
        viewIdResourceName = AccessibilityNodeTraversal.FirefoxBar.EDIT_ID
        isEditable = true
        isFocused = focused
        text = "https://example.org/results?q=cats"
    }

    @Test fun `bar showing a URL is tapped, then the focused edit field takes the text`() {
        urlBar()
        assertFalse(traversal.typeInFocusedField(root, "dogs"))
        assertTrue(traversal.tapAddressBar(root))
        assertEquals(listOf("url"), clicks)
        editBar() // Firefox swaps in the edit field after the tap
        assertTrue(traversal.typeInFocusedField(root, "dogs"))
        assertEquals(listOf("dogs"), written)
    }

    @Test fun `empty bar is found by its hint without any tap`() {
        node("hint") {
            isEditable = true
            hintText = "Search or enter address"
            text = "Search or enter address"
            isShowingHintText = true
        }
        val outcome = traversal.findAndType(root, "Search or enter address", "cats")
        assertTrue(outcome.typed)
        assertEquals(listOf("cats"), written)
        assertTrue(clicks.isEmpty())
    }

    @Test fun `bar already in edit mode is typed into without a tap`() {
        editBar()
        assertTrue(traversal.typeInFocusedField(root, "cats"))
        assertEquals(listOf("cats"), written)
        assertTrue(clicks.isEmpty())
    }

    @Test fun `no bar at all means nothing is typed and nothing is tapped`() {
        node("page") { text = "A results page" }
        assertFalse(traversal.typeInFocusedField(root, "cats"))
        assertFalse(traversal.tapAddressBar(root))
        assertTrue(written.isEmpty() && clicks.isEmpty())
    }

    @Test fun `an editable node that is not focused is not typed into`() {
        editBar(focused = false)
        assertFalse(traversal.typeInFocusedField(root, "cats"))
        assertTrue(written.isEmpty())
    }

    @Test fun `two focused editable nodes are ambiguous and nothing is typed`() {
        editBar()
        node("other") { isEditable = true; isFocused = true }
        assertFalse(traversal.typeInFocusedField(root, "cats"))
        assertTrue(written.isEmpty())
    }

    @Test fun `the bar can be found by its description`() {
        node("desc") { contentDescription = "Address bar"; isClickable = true }
        assertTrue(traversal.tapAddressBar(root))
        assertEquals(listOf("desc"), clicks)
    }

    @Test fun `the edit-mode id is tapped before the plain one`() {
        urlBar()
        node("edit2") { viewIdResourceName = AccessibilityNodeTraversal.FirefoxBar.EDIT_ID; isClickable = true }
        assertTrue(traversal.tapAddressBar(root))
        assertEquals(listOf("edit2"), clicks)
    }
}
