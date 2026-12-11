package com.opendroid.ai.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GateSetupPolicyTest {

    @Test
    fun `a first run creates the key and its token`() {
        assertEquals(GateSetup.CREATE_NEW, gateSetup(keyExists = false, tokenExists = false, invalidated = false))
    }

    @Test
    fun `an interrupted first setup stores the token on the existing key`() {
        assertEquals(GateSetup.SETUP_TOKEN, gateSetup(keyExists = true, tokenExists = false, invalidated = false))
    }

    @Test
    fun `every normal use decrypts the token`() {
        assertEquals(GateSetup.DECRYPT, gateSetup(keyExists = true, tokenExists = true, invalidated = false))
    }

    @Test
    fun `a token without its key is locked and the key is not recreated`() {
        assertEquals(GateSetup.LOCKED, gateSetup(keyExists = false, tokenExists = true, invalidated = false))
    }

    @Test
    fun `the sequence is create, then decrypt, and never create again`() {
        val firstUse = gateSetup(keyExists = false, tokenExists = false, invalidated = false)
        assertEquals(GateSetup.CREATE_NEW, firstUse)

        val secondUse = gateSetup(keyExists = true, tokenExists = true, invalidated = false)
        assertEquals(GateSetup.DECRYPT, secondUse)
        assertTrue(secondUse != GateSetup.CREATE_NEW)

        // Once the key exists, no later state may create it again.
        listOf(false to true, true to false, true to true).forEach { (key, token) ->
            assertTrue(
                "key=$key token=$token",
                gateSetup(keyExists = key, tokenExists = token, invalidated = false) != GateSetup.CREATE_NEW
            )
        }
        assertTrue(
            gateSetup(keyExists = true, tokenExists = true, invalidated = true) == GateSetup.LOCKED
        )
    }

    @Test
    fun `an invalidated key is locked in every combination`() {
        val combos = listOf(false to false, true to false, true to true, false to true)
        combos.forEach { (key, token) ->
            assertTrue(
                "key=$key token=$token",
                gateSetup(keyExists = key, tokenExists = token, invalidated = true) == GateSetup.LOCKED
            )
        }
    }
}
