package com.opendroid.ai.core.security

import android.app.Activity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The activity that can show a BiometricPrompt. MainActivity attaches in onResume and
 * detaches in onPause, so [current] is non-null only while the app is on screen and can
 * really show a prompt. A gate call with no activity is denied, never retried later.
 */
@Singleton
class GateActivityProvider @Inject constructor() {
    @Volatile
    var current: Activity? = null
        private set

    fun attach(activity: Activity) {
        current = activity
    }

    /** Clears only if [activity] is still the current one; a newer instance stays attached. */
    fun detach(activity: Activity) {
        synchronized(this) {
            if (current === activity) current = null
        }
    }
}
