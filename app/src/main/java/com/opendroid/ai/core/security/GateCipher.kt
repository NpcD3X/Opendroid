package com.opendroid.ai.core.security

import java.security.Key
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * One way to build both the encrypt and decrypt cipher for the gate, so they always apply
 * the same AAD. Keystore may reject updateAAD before the fingerprint authenticates, so the
 * AAD is applied after success when that happens; [applyAadAfterAuthentication] does that
 * once, on the cipher the platform returned.
 */
internal class GateCipher private constructor(
    val cipher: Cipher,
    private val aad: ByteArray,
    private var aadApplied: Boolean
) {
    fun applyAadAfterAuthentication(authenticated: Cipher = cipher): Boolean {
        if (aadApplied) return true
        return try {
            authenticated.updateAAD(aad)
            aadApplied = true
            true
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        val DEFAULT_AAD: ByteArray = "opendroid.biometric_gate.v1".toByteArray(Charsets.UTF_8)

        /** The one helper: same transformation, same AAD, encrypt or decrypt. */
        fun create(
            mode: Int,
            key: Key,
            iv: ByteArray? = null,
            aad: ByteArray = DEFAULT_AAD
        ): GateCipher {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            if (mode == Cipher.DECRYPT_MODE) {
                requireNotNull(iv) { "decrypt needs an IV" }
                cipher.init(mode, key, GCMParameterSpec(TAG_BITS, iv))
            } else {
                cipher.init(mode, key)
            }
            var applied = false
            try {
                cipher.updateAAD(aad)
                applied = true
            } catch (e: Exception) {
                // Keystore refuses AAD before authentication; apply it after success.
            }
            return GateCipher(cipher, aad, applied)
        }

        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
    }
}
