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
import javax.crypto.spec.GCMParameterSpec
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
// NewApi/PrivateApi: the prompt class and its nested types exist only from API 28, and
// API 36 changed the prompt shape; every use is behind the MIN_API check and reflection.
// ApplySharedPref/UseKtx: the token must be durably written before the action is allowed.
@SuppressLint("NewApi", "PrivateApi", "ApplySharedPref", "UseKtx")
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
        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
        } catch (e: Exception) {
            return GateResult.Denied(FAILED_MESSAGE)
        }
        when (val outcome = prompt(cipher, reason)) {
            PromptOutcome.Success -> Unit
            is PromptOutcome.Denied -> return GateResult.Denied(outcome.message)
        }
        val token = ByteArray(TOKEN_BYTES).also { random.nextBytes(it) }
        return try {
            val ciphertext = cipher.doFinal(token)
            storeToken(cipher.iv, ciphertext)
            GateResult.Allowed
        } catch (e: Exception) {
            GateResult.Denied(FAILED_MESSAGE)
        }
    }

    private suspend fun decryptToken(reason: String): GateResult {
        val key = loadKey() ?: return GateResult.Denied(LOCKED_MESSAGE)
        val iv = storedIv() ?: return GateResult.Denied(LOCKED_MESSAGE)
        val ciphertext = storedToken() ?: return GateResult.Denied(LOCKED_MESSAGE)

        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
                updateAAD(AAD.toByteArray(Charsets.UTF_8))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            return GateResult.Denied(LOCKED_MESSAGE)
        } catch (e: UnrecoverableKeyException) {
            return GateResult.Denied(LOCKED_MESSAGE)
        } catch (e: Exception) {
            return GateResult.Denied(FAILED_MESSAGE)
        }

        when (val outcome = prompt(cipher, reason)) {
            PromptOutcome.Success -> Unit
            is PromptOutcome.Denied -> return GateResult.Denied(outcome.message)
        }

        return try {
            cipher.doFinal(ciphertext)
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
                        if (continuation.isActive) continuation.resume(PromptOutcome.Success)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (continuation.isActive) {
                            continuation.resume(PromptOutcome.Denied(messageForError(errorCode)))
                        }
                    }
                }

                // API 36 replaced PromptInfo with BiometricPrompt.Builder and a different
                // authenticate() signature; older releases still have PromptInfo. Reflection
                // keeps one class valid on every release from 28 up.
                val started = try {
                    if (Build.VERSION.SDK_INT >= API_WITH_PROMPT_BUILDER) {
                        startPromptBuilder(activity, executor, cipher, reason, cancellation, callback, continuation)
                    } else {
                        startPromptInfo(activity, executor, cipher, reason, cancellation, callback)
                    }
                } catch (e: Throwable) {
                    false
                }
                if (!started) {
                    if (continuation.isActive) continuation.resume(PromptOutcome.Denied(FAILED_MESSAGE))
                    return@suspendCancellableCoroutine
                }
                continuation.invokeOnCancellation { cancellation.cancel() }
            }
        }
    }

    /** Android 16 (API 36) shape. */
    private fun startPromptBuilder(
        activity: android.app.Activity,
        executor: java.util.concurrent.Executor,
        cipher: Cipher,
        reason: String,
        cancellation: android.os.CancellationSignal,
        callback: BiometricPrompt.AuthenticationCallback,
        continuation: kotlinx.coroutines.CancellableContinuation<PromptOutcome>
    ): Boolean {
        val promptClass = Class.forName(PROMPT_CLASS)
        val builderClass = Class.forName("$PROMPT_CLASS\$Builder")
        val builder = builderClass.getConstructor(Context::class.java).newInstance(activity)
        builderClass.getMethod("setTitle", CharSequence::class.java).invoke(builder, "Confirm with your fingerprint")
        builderClass.getMethod("setSubtitle", CharSequence::class.java).invoke(builder, reason.take(80))
        builderClass.getMethod(
            "setNegativeButton",
            CharSequence::class.java,
            java.util.concurrent.Executor::class.java,
            android.content.DialogInterface.OnClickListener::class.java
        ).invoke(builder, "Cancel", executor, android.content.DialogInterface.OnClickListener { _, _ ->
            cancellation.cancel()
            if (continuation.isActive) continuation.resume(PromptOutcome.Denied(CANCELLED_MESSAGE))
        })
        builderClass.getMethod("setAllowedAuthenticators", Int::class.javaPrimitiveType)
            .invoke(builder, BIOMETRIC_STRONG)
        val prompt = builderClass.getMethod("build").invoke(builder)
        promptClass.getMethod(
            "authenticate",
            BiometricPrompt.CryptoObject::class.java,
            android.os.CancellationSignal::class.java,
            java.util.concurrent.Executor::class.java,
            BiometricPrompt.AuthenticationCallback::class.java
        ).invoke(prompt, BiometricPrompt.CryptoObject(cipher), cancellation, executor, callback)
        return true
    }

    /** Android 9 to 15 (API 28-35) shape. */
    private fun startPromptInfo(
        activity: android.app.Activity,
        executor: java.util.concurrent.Executor,
        cipher: Cipher,
        reason: String,
        cancellation: android.os.CancellationSignal,
        callback: BiometricPrompt.AuthenticationCallback
    ): Boolean {
        val promptClass = Class.forName(PROMPT_CLASS)
        val prompt = promptClass.getConstructor(
            Context::class.java,
            java.util.concurrent.Executor::class.java,
            BiometricPrompt.AuthenticationCallback::class.java
        ).newInstance(activity, executor, callback)

        val infoClass = Class.forName("$PROMPT_CLASS\$PromptInfo")
        val infoBuilderClass = Class.forName("$PROMPT_CLASS\$PromptInfo\$Builder")
        val infoBuilder = infoBuilderClass.getConstructor().newInstance()
        infoBuilderClass.getMethod("setTitle", CharSequence::class.java).invoke(infoBuilder, "Confirm with your fingerprint")
        infoBuilderClass.getMethod("setSubtitle", CharSequence::class.java).invoke(infoBuilder, reason.take(80))
        infoBuilderClass.getMethod("setNegativeButtonText", CharSequence::class.java).invoke(infoBuilder, "Cancel")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            infoBuilderClass.getMethod("setAllowedAuthenticators", Int::class.javaPrimitiveType)
                .invoke(infoBuilder, BIOMETRIC_STRONG)
        }
        val info = infoBuilderClass.getMethod("build").invoke(infoBuilder)

        promptClass.getMethod(
            "authenticate",
            infoClass,
            BiometricPrompt.CryptoObject::class.java,
            android.os.CancellationSignal::class.java,
            java.util.concurrent.Executor::class.java,
            BiometricPrompt.AuthenticationCallback::class.java
        ).invoke(prompt, info, BiometricPrompt.CryptoObject(cipher), cancellation, executor, callback)
        return true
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
        data object Success : PromptOutcome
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
        const val CANCELLED_MESSAGE = "Cancelled, so I won't do this."
        const val LOCKED_OUT_MESSAGE = "Too many fingerprint attempts. Try again later."
        const val FAILED_MESSAGE = "The fingerprint check failed, so I won't do this."

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val PROMPT_CLASS = "android.hardware.biometrics.BiometricPrompt"
        private const val API_WITH_PROMPT_BUILDER = 36
        // Authenticators.BIOMETRIC_STRONG; kept as a number because API 30-35 and 36
        // expose it from different classes. No credential authenticator is ever passed.
        private const val BIOMETRIC_STRONG = 0x000F
        private const val KEY_ALIAS = "opendroid.biometric_gate.aes_gcm.v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val KEY_BITS = 256
        private const val TOKEN_BYTES = 32
        private const val AAD = "opendroid.biometric_gate.v1"
        private const val PREFERENCES_NAME = "opendroid_biometric_gate"
        private const val PREF_IV = "token_iv"
        private const val PREF_TOKEN = "token"
    }
}
