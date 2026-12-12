package com.opendroid.ai.core.security

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source tripwires for the gate. They fail if a device-credential fallback, a boolean
 * approval, a cached approval or a key re-creation path is added.
 */
class BiometricGateSourceGuardTest {

    private val moduleDir: File = listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }
    private val mainDir = File(moduleDir, "src/main")
    private val ai = File(mainDir, "java/com/opendroid/ai")

    private fun mainKotlin() = mainDir.walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .toList()

    private fun gateFiles() = listOf(
        File(ai, "core/security/BiometricGate.kt"),
        File(ai, "core/security/AndroidBiometricGate.kt"),
        File(ai, "core/security/GateSetupPolicy.kt"),
        File(ai, "core/security/GateCipher.kt"),
        File(ai, "core/security/GateSupport.kt"),
        File(ai, "core/security/BiometricAvailability.kt"),
        File(ai, "core/security/GateActivityProvider.kt"),
        File(ai, "core/security/BiometricGateModule.kt")
    ).also { files -> files.forEach { assertTrue("missing ${it.path}", it.isFile) } }

    @Test fun `no device credential may appear in any source file`() {
        val offenders = mainKotlin().filter {
            Regex("DEVICE_CREDENTIAL|setDeviceCredentialAllowed").containsMatchIn(it.readText())
        }
        assertEquals(emptyList<File>(), offenders)
    }

    @Test fun `the gate result cannot be a boolean or a saved flag`() {
        val gate = File(ai, "core/security/BiometricGate.kt").readText()

        assertTrue(gate.contains("data object Allowed"))
        assertTrue(!gate.contains("Boolean"))
        assertTrue(!gate.contains("isAllowed"))
        assertTrue(!gate.contains("var allowed"))
        assertTrue(!gate.contains("approved = true"))
    }

    @Test fun `a key is never deleted or recreated by the gate`() {
        gateFiles().forEach { file ->
            val code = file.readText()
            assertTrue(file.name, !code.contains("deleteEntry"))
            assertTrue(file.name, !code.contains("resetForReentry"))
            assertTrue(file.name, !code.contains("deleteAlias"))
        }
    }

    @Test fun `every prompt uses a CryptoObject and a fresh cipher`() {
        val gate = File(ai, "core/security/AndroidBiometricGate.kt").readText()

        assertTrue(gate.contains("BiometricPrompt.CryptoObject(cipher)"))
        // Calls are serialized (and time-limited) by TimedGate, which holds the Mutex.
        assertTrue(gate.contains("TimedGate(PROMPT_TIMEOUT_MS)"))
        assertTrue(File(ai, "core/security/GateSupport.kt").readText().contains("Mutex"))
        // No approval cache of any kind.
        assertTrue(!Regex("cachedApproval|lastAuth|approvedOnce|grantedOnce").containsMatchIn(gate))
    }

    @Test fun `only an invalidated or unrecoverable key locks the gate`() {
        val gate = File(ai, "core/security/AndroidBiometricGate.kt").readText()
        val support = File(ai, "core/security/GateSupport.kt").readText()

        assertTrue(support.contains("is KeyPermanentlyInvalidatedException || current is UnrecoverableKeyException"))
        // The locked message is used for the "not set up" policy outcome and via keyFailureMessage only.
        assertEquals(1, Regex("Denied\\(LOCKED_MESSAGE\\)").findAll(gate).count())
    }

    @Test fun `the platform Builder is used directly, with no reflection`() {
        val gate = File(ai, "core/security/AndroidBiometricGate.kt").readText()

        assertTrue(gate.contains("BiometricPrompt.Builder(activity)"))
        assertTrue(gate.contains("prompt.authenticate("))
        assertTrue(!gate.contains("Class.forName"))
        assertTrue(!gate.contains("java.lang.reflect"))
    }

    @Test fun `both cipher directions go through one helper and use no AAD`() {
        val gate = File(ai, "core/security/AndroidBiometricGate.kt").readText()
        val helper = File(ai, "core/security/GateCipher.kt").readText()

        assertTrue(gate.contains("GateCipher.create(Cipher.ENCRYPT_MODE"))
        assertTrue(gate.contains("GateCipher.create(Cipher.DECRYPT_MODE"))
        assertTrue(!gate.contains("updateAAD"))
        assertTrue(!helper.contains("updateAAD"))
        assertTrue(!gate.contains("applyAadAfterAuthentication"))
    }

    @Test fun `phones below API 30 are denied and the key needs per-use strong authentication`() {
        val gate = File(ai, "core/security/AndroidBiometricGate.kt").readText()

        assertTrue(gate.contains("MIN_API = 30"))
        assertTrue(gate.contains("setUserAuthenticationRequired(true)"))
        assertTrue(gate.contains("setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)"))
        // The pre-30 key branch and the pre-30 strength-unchecked path are gone.
        assertTrue(!gate.contains("setUserAuthenticationValidityDurationSeconds"))
        assertTrue(!gate.contains("STRENGTH_UNCHECKED_MESSAGE"))
        assertTrue(gate.contains("setInvalidatedByBiometricEnrollment(true)"))
    }
}
