package com.opendroid.ai.core.guard

/**
 * Decides whether the agent may read or act on the screen right now.
 *
 * It sees only a package name and a few flags per window, never window content. The agent
 * is "blind" unless exactly one thing is true: the window the user is looking at is an
 * ordinary app window of an allow-listed app, and nothing else is on top of it or beside it.
 * Anything else (another app, the notification shade, a system dialog, an overlay, split
 * screen, picture-in-picture) means PAUSED: nothing is read, nothing is sent to the model,
 * no action runs, and the user is told.
 */
object ScreenGate {

    // Values of android.view.accessibility.AccessibilityWindowInfo.TYPE_*, kept here so the
    // rule can be unit-tested on the JVM without the Android framework.
    const val TYPE_APPLICATION = 1
    const val TYPE_INPUT_METHOD = 2
    const val TYPE_SYSTEM = 3
    const val TYPE_ACCESSIBILITY_OVERLAY = 4
    const val TYPE_SPLIT_SCREEN_DIVIDER = 5
    const val TYPE_MAGNIFICATION_OVERLAY = 6

    data class WindowSnapshot(
        val type: Int,
        val packageName: String?,
        val isActive: Boolean,
        val isFocused: Boolean
    )

    sealed class Decision {
        /** Safe to read and act, in [packageName] only. */
        data class Allowed(val packageName: String) : Decision()

        /** Not safe; [reason] is a short plain sentence shown to the user (never screen content). */
        data class Paused(val reason: String) : Decision()
    }

    fun evaluate(windows: List<WindowSnapshot>): Decision {
        if (windows.isEmpty()) return Decision.Paused("I can't tell which app is on screen, so I stopped.")

        val active = windows.filter { it.isActive }
        if (active.size != 1) return Decision.Paused("I can't tell which window is in front, so I stopped.")
        val front = active.single()
        if (front.type != TYPE_APPLICATION) {
            return Decision.Paused("Something other than an app is in front (for example the notification shade), so I stopped.")
        }
        val pkg = front.packageName
        if (!AppPolicy.isAllowed(pkg)) {
            return Decision.Paused("The app in front is not on the allowed list, so I stopped and did not look at it.")
        }

        for (other in windows) {
            if (other === front) continue
            when (other.type) {
                TYPE_INPUT_METHOD -> Unit // never read: only the allowed app's own window is ever captured
                TYPE_ACCESSIBILITY_OVERLAY, TYPE_MAGNIFICATION_OVERLAY, TYPE_SPLIT_SCREEN_DIVIDER ->
                    return Decision.Paused("An overlay or split screen is showing, so I stopped.")
                TYPE_APPLICATION ->
                    return Decision.Paused("Another app window is showing next to this one, so I stopped.")
                else -> if (other.isFocused) {
                    return Decision.Paused("A system window has focus, so I stopped.")
                }
            }
        }
        return Decision.Allowed(pkg!!)
    }
}
