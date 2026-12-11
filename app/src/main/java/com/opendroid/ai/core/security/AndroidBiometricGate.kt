package com.opendroid.ai.core.security

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.security.SecureRandom
import java.security.UnrecoverableKeyException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * The production gate: an Android-Keystore AES-GCM key that needs a fresh biometric
 * authentication for every operation, and a small token that only a successful
 * BiometricPrompt CryptoObject can decrypt.
 *
 * Option C scope: platform BiometricPrompt on Android 9 (API 28) and later. API 26-27 are
 * denied with a plain message. There is no device-credential fallback and no cached
 * approval: every call builds a new cipher and asks again.
 *
 * If the key was invalidated because the enrolled fingerprints changed, the gate denies
 * and stops. It never deletes, recreates or re-confirms the key; only clearing the app's
 * data sets it up again.
 */
// NewApi: BiometricPrompt exists only from API 28 and setAllowedAuthenticators from API 30;
// every use is behind a version check. ApplySharedPref/UseKtx: the token must be durably
// written before the action is allowed.
@SuppressLint("NewApi", "ApplySharedPref", "UseKtx")
@Singleton
class AndroidBiometricGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val activityProvider: GateActivityProvider
) : BiometricGate {

    private val mutex = Mutex()
    private val random = SecureRandom()
    private val prefs by lazy {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    override suspend fun authorize(reason: String): GateResult = mutex.withLock {
        if (Build.VERSION.SDK_INT < MIN_API) return@withLock GateResult.Denied(UNSUPPORTED_MESSAGE)

        availabilityProblem()?.let { return@withLock GateResult.Denied(it) }

        val keyExists = try {
            keyStore().containsAlias(KEY_ALIAS)
        } catch (e: Exception) {
            return@withLock GateResult.Denied(LOCKED_MESSAGE)
        }
        val tokenExists = storedIv() != null && storedToken() != null

        when (gateSetup(keyExists = keyExists, tokenExists = tokenExists, invalidated = false)) {
            GateSetup.LOCKED -> GateResult.Denied(LOCKED_MESSAGE)
            GateSetup.CREATE_NEW -> setUpNewKey(reason)
            GateSetup.SETUP_TOKEN -> setUpToken(reason)
            GateSetup.DECRYPT -> decryptToken(reason)
        }
    }

    private suspend fun setUpNewKey(reason: String): GateResult {
        try {
            generateKey()
        } catch (e: Exception) {
            return GateResult.Denied(FAILED_MESSAGE)
        }
        return setUpToken(reason)
    }

    private suspend fun setUpToken(reason: String): GateResult {
        val key = loadKey() ?: return GateResult.Denied(LOCKED_MESSAGE)
        val gateCipher = try {
            GateCipher.create(Cipher.ENCRYPT_MODE, key)
        } catch (e: KeyPermanentlyInvalidatedException) {
            return GateResult.Denied(LOCKED_MESSAGE)
        } catch (e: UnrecoverableKeyException) {
            return GateResult.Denied(LOCKED_MESSAGE)
        } catch (e: Exception) {
            return GateResult.Denied(FAILED_MESSAGE)
        }
        val authenticated = when (val outcome = prompt(gateCipher.cipher, reason)) {
            is PromptOutcome.Success -> outcome.cipher
            is PromptOutcome.Denied -> return GateResult.Denied(outcome.message)
        }
        if (!gateCipher.applyAadAfterAuthentication(authenticated)) {
            return GateResult.Denied(FAILED_MESSAGE)
        }
        val token = ByteArray(TOKEN_BYTES).also { random.nextBytes(it) }
        return try {
            val ciphertext = gateCipher.cipher.doFinal(token)
            storeToken(gateCipher.cipher.iv, ciphertext)
            GateResult.Allowed
        } catch (e: Exception) {
            GateResult.Denied(FAILED_MESSAGE)
        }
    }

    private suspend fun decryptToken(reason: String): GateResult {
        val key = loadKey() ?: return GateResult.Denied(LOCKED_MESSAGE)
        val iv = storedIv() ?: return GateResult.Denied(LOCKED_MESSAGE)
        val ciphertext = storedToken() ?: return GateResult.Denied(LOCKED_MESSAGE)

        val gateCipher = try {
            GateCipher.create(Cipher.DECRYPT_MODE, key, iv)
        } catch (e: KeyPermanentlyInvalidatedException) {
            return GateResult.Denied(LOCKED_MESSAGE)
        } catch (e: UnrecoverableKeyException) {
            return GateResult.Denied(LOCKED_MESSAGE)
        } catch (e: Exception) {
            return GateResult.Denied(FAILED_MESSAGE)
        }

        val authenticated = when (val outcome = prompt(gateCipher.cipher, reason)) {
            is PromptOutcome.Success -> outcome.cipher
            is PromptOutcome.Denied -> return GateResult.Denied(outcome.message)
        }
        if (!gateCipher.applyAadAfterAuthentication(authenticated)) {
            return GateResult.Denied(FAILED_MESSAGE)
        }

        return try {
            gateCipher.cipher.doFinal(ciphertext)
            GateResult.Allowed
        } catch (e: Exception) {
            // A tampered token or a key that no longer matches: locked, never recreated.
            GateResult.Denied(LOCKED_MESSAGE)
        }
    }

    private suspend fun prompt(cipher: Cipher, reason: String): PromptOutcome {
        val activity = activityProvider.current ?: return PromptOutcome.Denied(NO_SCREEN_MESSAGE)
        if (Build.VERSION.SDK_INT < MIN_API) return PromptOutcome.Denied(UNSUPPORTED_MESSAGE)

        return withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                val executor = ContextCompat.getMainExecutor(activity)
                val cancellation = android.os.CancellationSignal()
                val callback = object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (continuation.isActive) {
                            continuation.resume(PromptOutcome.Success(result.cryptoObject?.cipher ?: cipher))
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (continuation.isActive) {
                            continuation.resume(PromptOutcome.Denied(messageForError(errorCode)))
                        }
                    }
                }

                try {
                    // The platform Builder path exists from API 28. setAllowedAuthenticators
                    // was added in API 30, so it is called only there.
                    val builder = BiometricPrompt.Builder(activity)
                        .setTitle("Confirm with your fingerprint")
                        .setSubtitle(reason.take(80))
                        .setNegativeButton(
                            "Cancel",
                            executor,
                            android.content.DialogInterface.OnClickListener { _, _ ->
                                cancellation.cancel()
                                if (continuation.isActive) {
                                    continuation.resume(PromptOutcome.Denied(CANCELLED_MESSAGE))
                                }
                            }
                        )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        builder.setAllowedAuthenticators(BIOMETRIC_STRONG)
                    }
                    val prompt = builder.build()
                    continuation.invokeOnCancellation { cancellation.cancel() }
                    prompt.authenticate(
                        BiometricPrompt.CryptoObject(cipher),
                        cancellation,
                        executor,
                        callback
                    )
                } catch (e: Throwable) {
                    if (continuation.isActive) continuation.resume(PromptOutcome.Denied(FAILED_MESSAGE))
                }
            }
        }
    }

    /** Before any prompt: specific, fail-closed refusals; API 28-29 cannot check strength. */
    private fun availabilityProblem(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return STRENGTH_UNCHECKED_MESSAGE
        return try {
            biometricAvailabilityProblem(context)
        } catch (e: Exception) {
            UNAVAILABLE_MESSAGE
        }
    }

    // Platform error codes are stable across releases; API 36 renamed the constants.
    private fun messageForError(errorCode: Int): String = when (errorCode) {
        13, 5, 10 -> CANCELLED_MESSAGE // negative button, canceled, user canceled
        7, 9 -> LOCKED_OUT_MESSAGE // lockout, permanent lockout
        11, 12, 1 -> NO_BIOMETRICS_MESSAGE // no biometrics, no hardware, unavailable
        else -> FAILED_MESSAGE
    }

    private fun generateKey() {
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply {
            init(builder.build())
            generateKey()
        }
    }

    private fun loadKey(): SecretKey? = try {
        keyStore().getKey(KEY_ALIAS, null) as? SecretKey
    } catch (e: Exception) {
        null
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun storedIv(): ByteArray? = prefs.getString(PREF_IV, null)?.let {
        runCatching { Base64.getDecoder().decode(it) }.getOrNull()
    }

    private fun storedToken(): ByteArray? = prefs.getString(PREF_TOKEN, null)?.let {
        runCatching { Base64.getDecoder().decode(it) }.getOrNull()
    }

    private fun storeToken(iv: ByteArray, token: ByteArray) {
        prefs.edit()
            .putString(PREF_IV, Base64.getEncoder().encodeToString(iv))
            .putString(PREF_TOKEN, Base64.getEncoder().encodeToString(token))
            .commit()
    }

    private sealed interface PromptOutcome {
        data class Success(val cipher: Cipher) : PromptOutcome
        data class Denied(val message: String) : PromptOutcome
    }

    companion object {
        const val MIN_API = 28
        const val LOCKED_MESSAGE =
            "Your fingerprints changed, so I locked this for safety. To set it up again, clear this app's data."
        const val UNSUPPORTED_MESSAGE =
            "This phone's Android version can't confirm with a fingerprint, so I won't do this."
        const val NO_SCREEN_MESSAGE =
            "Open the app and try again: the fingerprint check needs the screen."
        const val NO_BIOMETRICS_MESSAGE =
            "No fingerprint is set up on this phone, so I can't confirm. I won't do this."
        const val NO_HARDWARE_MESSAGE =
            "This phone has no fingerprint sensor, so I won't do this."
        const val WEAK_ONLY_MESSAGE =
            "Your phone's biometric is not strong enough for this, so I won't do this."
        const val UNAVAILABLE_MESSAGE =
            "The fingerprint sensor is unavailable right now, so I won't do this."
        const val STRENGTH_UNCHECKED_MESSAGE =
            "This Android version can't check that your fingerprint is strong, so I won't do this."
        const val CANCELLED_MESSAGE = "Cancelled, so I won't do this."
        const val LOCKED_OUT_MESSAGE = "Too many fingerprint attempts. Try again later."
        const val FAILED_MESSAGE = "The fingerprint check failed, so I won't do this."

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "opendroid.biometric_gate.aes_gcm.v1"
        private const val KEY_BITS = 256
        private const val TOKEN_BYTES = 32
        private const val PREFERENCES_NAME = "opendroid_biometric_gate"
        private const val PREF_IV = "token_iv"
        private const val PREF_TOKEN = "token"

        // Authenticators.BIOMETRIC_STRONG. Numeric because the constant is exposed only
        // from API 30. No credential authenticator is ever passed.
        private const val BIOMETRIC_STRONG = 0x000F
    }
}

/**
 * Maps a BiometricManager strong-biometric result to a plain refusal; null means go ahead.
 * Tested directly because the API itself needs hardware.
 */
internal fun biometricAvailabilityMessage(strongResult: Int, weakResult: Int): String? = when (strongResult) {
    0 -> null // BIOMETRIC_SUCCESS
    12 -> AndroidBiometricGate.NO_HARDWARE_MESSAGE // BIOMETRIC_ERROR_NO_HARDWARE
    1 -> AndroidBiometricGate.UNAVAILABLE_MESSAGE // BIOMETRIC_ERROR_HW_UNAVAILABLE
    11 -> if (weakResult == 0) { // BIOMETRIC_ERROR_NONE_ENROLLED, weak succeeds: only weak enrolled
        AndroidBiometricGate.WEAK_ONLY_MESSAGE
    } else {
        AndroidBiometricGate.NO_BIOMETRICS_MESSAGE
    }
    15 -> AndroidBiometricGate.WEAK_ONLY_MESSAGE // BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED
    else -> AndroidBiometricGate.UNAVAILABLE_MESSAGE
}
