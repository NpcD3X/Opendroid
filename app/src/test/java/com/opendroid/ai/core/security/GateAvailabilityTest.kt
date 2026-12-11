package com.opendroid.ai.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GateAvailabilityTest {

    @Test fun `strong biometrics available goes ahead`() {
        assertNull(biometricAvailabilityMessage(strongResult = 0, weakResult = 0))
    }

    @Test fun `no hardware has its own message`() {
        assertEquals(AndroidBiometricGate.NO_HARDWARE_MESSAGE, biometricAvailabilityMessage(12, 12))
    }

    @Test fun `unavailable hardware has its own message`() {
        assertEquals(AndroidBiometricGate.UNAVAILABLE_MESSAGE, biometricAvailabilityMessage(1, 1))
    }

    @Test fun `none enrolled and no weak biometric gives the no-enrollment message`() {
        assertEquals(
            AndroidBiometricGate.NO_BIOMETRICS_MESSAGE,
            biometricAvailabilityMessage(strongResult = 11, weakResult = 11)
        )
    }

    @Test fun `weak enrolled but strong not gives the weak-only message`() {
        assertEquals(
            AndroidBiometricGate.WEAK_ONLY_MESSAGE,
            biometricAvailabilityMessage(strongResult = 11, weakResult = 0)
        )
    }

    @Test fun `a security update that only leaves weak gives the weak-only message`() {
        assertEquals(
            AndroidBiometricGate.WEAK_ONLY_MESSAGE,
            biometricAvailabilityMessage(strongResult = 15, weakResult = 0)
        )
    }

    @Test fun `an unknown result is refused as unavailable`() {
        assertEquals(
            AndroidBiometricGate.UNAVAILABLE_MESSAGE,
            biometricAvailabilityMessage(strongResult = 99, weakResult = 0)
        )
    }
}
