package com.opendroid.ai.core.security

import android.app.Activity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The activity that can show a BiometricPrompt. MainActivity sets it while it exists and
 * clears it on destroy; a gate call with no activity is denied, never retried later.
 */
@Singleton
class GateActivityProvider @Inject constructor() {
    @Volatile
    var current: Activity? = null
}
