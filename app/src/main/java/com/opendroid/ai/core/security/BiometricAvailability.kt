package com.opendroid.ai.core.security

import android.content.Context
import android.annotation.SuppressLint
import android.hardware.biometrics.BiometricManager
import android.os.Build

/**
 * API 30+ availability check. Kept in its own file so Android 9 (API 28-29), where the
 * strength selector and this class do not exist, never loads it.
 */
@SuppressLint("NewApi")
internal fun biometricAvailabilityProblem(context: Context): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val manager = context.getSystemService(BiometricManager::class.java)
        ?: return AndroidBiometricGate.UNAVAILABLE_MESSAGE
    val strong = manager.canAuthenticate(BIOMETRIC_STRONG)
    val weakIfNeeded = if (strong == NONE_ENROLLED || strong == SECURITY_UPDATE_REQUIRED) {
        manager.canAuthenticate(BIOMETRIC_WEAK)
    } else {
        strong
    }
    return biometricAvailabilityMessage(strong, weakIfNeeded)
}

private const val BIOMETRIC_STRONG = 0x000F
private const val BIOMETRIC_WEAK = 0x00FF
private const val NONE_ENROLLED = 11
private const val SECURITY_UPDATE_REQUIRED = 15
