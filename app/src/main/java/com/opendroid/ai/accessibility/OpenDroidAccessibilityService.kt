package com.opendroid.ai.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.opendroid.ai.core.guard.AppPolicy
import com.opendroid.ai.core.guard.ScreenGate
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import android.os.Build

@AndroidEntryPoint
class OpenDroidAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var nodeTraversal: AccessibilityNodeTraversal

    private val imeSubmitLabels = listOf("search", "go", "send", "done", "submit", "ok", "enter")

    /** Why the last read was refused, shown to the user. Never contains screen content. */
    @Volatile
    var lastPauseReason: String? = null
        private set

    /** The gate decision right now. Looks only at package names and window flags. */
    /** True when the keyguard is showing or the screen is off. A run never carries on through a lock. */
    fun isDeviceLockedOrOff(): Boolean {
        val keyguard = getSystemService(android.content.Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        val power = getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        return keyguard?.isKeyguardLocked == true || power?.isInteractive == false
    }

    fun currentGate(): ScreenGate.Decision {
        val snapshots = try {
            windows.map { w ->
                // Only an ordinary app window is asked for its package name. The keyboard,
                // system and overlay windows are described by type alone and never opened.
                var pkg: String? = null
                if (w.type == ScreenGate.TYPE_APPLICATION) {
                    val root = w.root
                    pkg = root?.packageName?.toString()
                    root?.recycle()
                }
                ScreenGate.WindowSnapshot(w.type, pkg, w.isActive, w.isFocused)
            }
        } catch (e: Exception) {
            emptyList()
        }
        val decision = ScreenGate.evaluate(snapshots)
        lastPauseReason = (decision as? ScreenGate.Decision.Paused)?.reason
        return decision
    }

    /**
     * The only way any code in this service reaches a screen. Returns the root of the front
     * window if and only if the gate allows it and the root itself belongs to an allowed
     * package; otherwise null, so nothing is read.
     */
    private fun guardedRoot(): AccessibilityNodeInfo? {
        if (currentGate() !is ScreenGate.Decision.Allowed) return null
        val root = rootInActiveWindow ?: return null
        if (!AppPolicy.isAllowed(root.packageName)) {
            lastPauseReason = "The app in front is not on the allowed list, so I stopped and did not look at it."
            root.recycle()
            return null
        }
        return root
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Nothing is recorded from events. (The old app-usage recording was removed.)
    }

    override fun onInterrupt() {
        // Handle interruption
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    // --- Node Automation Methods ---

    fun findAndClick(text: String): Boolean {
        val rootNode = guardedRoot() ?: return false
        return nodeTraversal.findAndClick(rootNode, text)
    }

    fun findAndClickById(viewId: String): Boolean {
        val rootNode = guardedRoot() ?: return false
        val nodes = rootNode.findAccessibilityNodeInfosByViewId(viewId)
        for (node in nodes) {
            if (node.isClickable) {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                node.recycle()
                return true
            }
            var parent = node.parent
            while (parent != null) {
                if (parent.isClickable) {
                    parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    parent.recycle()
                    node.recycle()
                    return true
                }
                parent = parent.parent
            }
            node.recycle()
        }
        return false
    }

    fun findAndType(searchText: String, content: String): Boolean =
        findAndTypeOutcome(searchText, content).typed

    fun findAndTypeOutcome(searchText: String, content: String): TypeOutcome {
        val rootNode = guardedRoot() ?: return TypeOutcome.NOT_FOUND
        return nodeTraversal.findAndType(rootNode, searchText, content)
    }

    fun typeInFocusedField(content: String): Boolean {
        val rootNode = guardedRoot() ?: return false
        return nodeTraversal.typeInFocusedField(rootNode, content)
    }

    fun tapAddressBar(): Boolean {
        val rootNode = guardedRoot() ?: return false
        return nodeTraversal.tapAddressBar(rootNode)
    }

    fun findAndTypeById(viewId: String, content: String): Boolean {
        val rootNode = guardedRoot() ?: return false
        val nodes = rootNode.findAccessibilityNodeInfosByViewId(viewId)
        for (node in nodes) {
            if (node.isEditable) {
                val arguments = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, content)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
                node.recycle()
                return true
            }
            node.recycle()
        }
        return false
    }

    /**
     * Performs the IME 'enter/search/go' action on the currently focused editable
     * field — used to submit a search box after TYPE_TEXT/TYPE_ID types into it.
     * Uses AccessibilityNodeInfo.ACTION_IME_ENTER on API 30+ (the only reliable way
     * to trigger the IME action programmatically). On older API levels — or if that
     * fails — falls back to tapping a nearby clickable control whose label reads like
     * a submit action ("search", "go", "send", "done", "submit", "ok", "enter").
     */
    fun performImeEnter(): Boolean {
        val focusedNode = guardedRoot()?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val success = if (focusedNode != null) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    focusedNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                } else {
                    false
                }
            } finally {
                focusedNode.recycle()
            }
        } else {
            false
        }
        return success || performSubmitFallback()
    }

    private fun performSubmitFallback(): Boolean {
        val rootNode = guardedRoot() ?: return false
        val result = nodeTraversal.findAndClickSubmitControl(rootNode, imeSubmitLabels)
        rootNode.recycle()
        return result
    }

    fun performScroll(forward: Boolean): Boolean {
        val rootNode = guardedRoot() ?: return false
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        val success = performScrollOnNode(rootNode, action)
        rootNode.recycle()
        return success
    }

    private fun performScrollOnNode(node: AccessibilityNodeInfo, action: Int): Boolean {
        if (node.isScrollable) {
            return node.performAction(action)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (performScrollOnNode(child, action)) {
                child.recycle()
                return true
            }
            child.recycle()
        }
        return false
    }

    // --- Screen Text Extraction ---

    fun getScreenText(): String {
        val rootNode = guardedRoot() ?: return ""
        val text = nodeTraversal.screenText(rootNode)
        rootNode.recycle()
        return text
    }

    /**
     * Screenshots are switched off completely in this version: the full-display capture API
     * would include whatever is on screen, so it is not called anywhere. A later change may
     * add a window-only capture (Android 14+) behind a switch that is off by default.
     */
    @Suppress("FunctionOnlyReturningConstant")
    suspend fun takeScreenshotAndEncode(): String? = null

    companion object {
        @Volatile
        private var instance: OpenDroidAccessibilityService? = null

        fun getInstance(): OpenDroidAccessibilityService? = instance
    }
}
