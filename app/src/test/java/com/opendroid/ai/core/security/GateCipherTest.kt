package com.opendroid.ai.core.security

import java.security.Key
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException

/**
 * The gate's cipher helper, exercised with a plain software AES-GCM key (no Android).
 * The same helper is used with the Keystore key in production.
 */
class GateCipherTest {

    private val token = ByteArray(32) { (it * 7).toByte() }
    private val softwareKey: Key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test fun `encrypt then decrypt round trips with the same AAD`() {
        val encrypted = GateCipher.create(Cipher.ENCRYPT_MODE, softwareKey)
        assertTrue(encrypted.applyAadAfterAuthentication())
        val ciphertext = encrypted.cipher.doFinal(token)
        val iv = encrypted.cipher.iv

        val decrypted = GateCipher.create(Cipher.DECRYPT_MODE, softwareKey, iv)
        assertTrue(decrypted.applyAadAfterAuthentication())

        assertArrayEquals(token, decrypted.cipher.doFinal(ciphertext))
    }

    @Test fun `a different AAD fails the GCM tag`() {
        val encrypted = GateCipher.create(Cipher.ENCRYPT_MODE, softwareKey)
        val ciphertext = encrypted.cipher.doFinal(token)
        val iv = encrypted.cipher.iv

        val wrongAad = GateCipher.create(
            Cipher.DECRYPT_MODE,
            softwareKey,
            iv,
            "another-aad".toByteArray(Charsets.UTF_8)
        )

        assertThrows(AEADBadTagException::class.java) {
            wrongAad.cipher.doFinal(ciphertext)
        }
    }

    @Test fun `a changed token fails`() {
        val encrypted = GateCipher.create(Cipher.ENCRYPT_MODE, softwareKey)
        val ciphertext = encrypted.cipher.doFinal(token)
        val iv = encrypted.cipher.iv
        val tampered = ciphertext.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }

        val decrypted = GateCipher.create(Cipher.DECRYPT_MODE, softwareKey, iv)

        assertThrows(AEADBadTagException::class.java) {
            decrypted.cipher.doFinal(tampered)
        }
    }

    @Test fun `the deferred AAD step is idempotent`() {
        val cipher = GateCipher.create(Cipher.ENCRYPT_MODE, softwareKey)

        assertTrue(cipher.applyAadAfterAuthentication())
        assertTrue(cipher.applyAadAfterAuthentication())
    }

    @Test fun `fresh ciphers do not reuse the IV`() {
        val first = GateCipher.create(Cipher.ENCRYPT_MODE, softwareKey)
        first.cipher.doFinal(token)
        val second = GateCipher.create(Cipher.ENCRYPT_MODE, softwareKey)
        second.cipher.doFinal(token)

        assertNotEquals(first.cipher.iv.toList(), second.cipher.iv.toList())
    }

    @Test fun `a software key can be swapped for the Keystore key without changing the helper`() {
        // Same construction path as production; a SecretKeySpec just replaces the Keystore key.
        val rawKey = ByteArray(32) { (it + 1).toByte() }
        val key = SecretKeySpec(rawKey, "AES")
        val encrypted = GateCipher.create(Cipher.ENCRYPT_MODE, key, aad = GateCipher.DEFAULT_AAD)
        val ciphertext = encrypted.cipher.doFinal(token)
        val iv = encrypted.cipher.iv
        val custom = ByteArray(12).also { iv.copyInto(it) }

        val decrypted = GateCipher.create(
            Cipher.DECRYPT_MODE,
            key,
            custom,
            GateCipher.DEFAULT_AAD
        )
        assertArrayEquals(token, decrypted.cipher.doFinal(ciphertext))
    }

    @Test fun `a cipher that skipped the helper AAD cannot be read back`() {
        val key = SecretKeySpec(ByteArray(32) { (it + 3).toByte() }, "AES")
        val noAad = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        val ciphertext = noAad.doFinal(token)
        val iv = noAad.iv

        val helperDecrypt = GateCipher.create(Cipher.DECRYPT_MODE, key, iv)

        assertThrows(AEADBadTagException::class.java) {
            helperDecrypt.cipher.doFinal(ciphertext)
        }
    }
}
