package com.opendroid.ai.data.models

import kotlinx.serialization.Serializable

/**
 * Plan auto-approval mode. AUTO approves a plan only when every step's action
 * is in the granted allowlist and none is flagged neverAutoApprove; YOLO
 * still requires confirmation for actions flagged neverAutoApprove.
 */
@Serializable
enum class AutoMode {
    OFF, AUTO, YOLO;

    companion object {
        /**
         * Allowlist seeded on first run: only actions that read or wait and change nothing.
         * Per-action confirmation (plan PR 5) runs regardless of this list; plan PR 6 removes
         * the auto modes altogether.
         */
        val DEFAULT_GRANTS: Set<String> = setOf("GET_SCREEN_TEXT", "SCROLL", "WAIT", "ASK_USER")
    }
}
