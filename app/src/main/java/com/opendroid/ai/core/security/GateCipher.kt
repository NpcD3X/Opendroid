package com.opendroid.ai.core.security

import java.security.Key
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * One way to build both the encrypt and decrypt cipher for the gate, so they cannot drift.
 *
 * No AAD is used: the key's per-use fingerprint requirement and enrollment invalidation
 * are the protection, and Keystore's pre-authentication AAD behaviour is not relied on.
 */
internal class GateCipher private constructor(val cipher: Cipher) {

    companion object {
        /** The one helper: same transformation, encrypt or decrypt. */
        fun create(mode: Int, key: Key, iv: ByteArray? = null): GateCipher {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            if (mode == Cipher.DECRYPT_MODE) {
                requireNotNull(iv) { "decrypt needs an IV" }
                cipher.init(mode, key, GCMParameterSpec(TAG_BITS, iv))
            } else {
                cipher.init(mode, key)
            }
            return GateCipher(cipher)
        }

        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
    }
}
