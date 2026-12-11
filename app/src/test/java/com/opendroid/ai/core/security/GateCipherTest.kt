package com.opendroid.ai.core.security

import java.security.Key
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * The gate's cipher helper, exercised with a plain software AES-GCM key (no Android).
 * The same helper is used with the Keystore key in production.
 */
class GateCipherTest {

    private val token = ByteArray(32) { (it * 7).toByte() }
    private val softwareKey: Key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test fun `encrypt then decrypt round trips`() {
        val encrypted = GateCipher.create(Cipher.ENCRYPT_MODE, softwareKey)
        val ciphertext = encrypted.cipher.doFinal(token)
        val iv = encrypted.cipher.iv

        val decrypted = GateCipher.create(Cipher.DECRYPT_MODE, softwareKey, iv)

        assertArrayEquals(token, decrypted.cipher.doFinal(ciphertext))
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
        val encrypted = GateCipher.create(Cipher.ENCRYPT_MODE, key)
        val ciphertext = encrypted.cipher.doFinal(token)
        val iv = encrypted.cipher.iv
        val custom = ByteArray(12).also { iv.copyInto(it) }

        val decrypted = GateCipher.create(Cipher.DECRYPT_MODE, key, custom)

        assertArrayEquals(token, decrypted.cipher.doFinal(ciphertext))
    }
}
