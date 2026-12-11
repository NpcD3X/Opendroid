package com.opendroid.ai.core.security

/**
 * How the gate may proceed with the Keystore key and its token. Kept pure so the
 * "never recreate after invalidation" rule can be unit-tested without Android.
 */
internal enum class GateSetup {
    /** No key and no token yet: first setup, authenticated by the prompt itself. */
    CREATE_NEW,

    /** The key exists but its token does not (an interrupted first setup): prompt to store one. */
    SETUP_TOKEN,

    /** Both exist: every use must authenticate and decrypt the token. */
    DECRYPT,

    /** Anything inconsistent or invalidated: deny, and never recreate or delete the key. */
    LOCKED
}

internal fun gateSetup(keyExists: Boolean, tokenExists: Boolean, invalidated: Boolean): GateSetup = when {
    invalidated -> GateSetup.LOCKED
    keyExists && tokenExists -> GateSetup.DECRYPT
    !keyExists && !tokenExists -> GateSetup.CREATE_NEW
    keyExists -> GateSetup.SETUP_TOKEN
    // A token without its key cannot be trusted, and the key must not be recreated.
    else -> GateSetup.LOCKED
}
