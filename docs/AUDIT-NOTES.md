# AUDIT-NOTES

Running list of everything not verified, assumed, or left for later. Updated in every PR.
Nothing here has been built or run on a phone unless it says so. CI is the only compile check so far.

## Removal PR (plan PRs 3 + 4 + 2b)

### Not verified
- No local Android build exists. A static reference checker was used; CI `tests` is the first real compile.
- Dependency removal (Retrofit, Coil, Lottie, ML Kit GenAI, Shizuku, litertlm) and the pruned
  `verification-metadata.xml` are not build-verified. A CI failure about a missing checksum or class is possible.
- Only directly owned dependency groups were pruned from `verification-metadata.xml`; leftover transitive entries may remain.
- `gson` is now declared directly (2.11.0) because it was previously pulled in by Retrofit.
- Lint (UnusedResources, MissingPermission) has not been run. A resource scan found nothing unused, by script, not by lint.
- New tests (`OpenRouterProviderTest`, `SettingsViewModelApiKeyTest`, `RemovedCapabilityGuardTest`) were written without running them.
- Provider slugs/names/regions (`inceptron/fp4`, `baseten/fp8`, "listed as EU/US") come from the user and are unconfirmed.
- Foreground keep-alive service (`specialUse`): behaviour when the app is backgrounded or killed is untested on a phone.
- ML Kit / AICore network behaviour no longer exists; not separately checked.

### Left in place on purpose (dead or inert)
- Room tables/DAOs for social, notifications and models stay: exported schemas and migration tests block removal. Plan PR 9.
- Dead hooks in `AgentLoop` (`onSpeakCallback`, `AgentState.Listening/Speaking`) and `ChatScreen` (`VoiceWaveform`, `voiceError`, orb click).
- Dead `LLMConfig` fields (elevenLabs*, ollama*, copilotUrl, customEndpoints, showFloatingButton, fallbackProviders, lastModelFetch).
- Dead `ProviderSelectionPolicy`; ElevenLabs/HuggingFace credential ids in `ProviderCredentialStore`.
- `RadioToggleActions` still touches `TelephonyManager` (mobile data). Plan PR 5 cuts actions to the core.
- `PermissionModel` still lists permissions that are no longer declared. Plan PR 8.
- Remaining manifest permissions (Bluetooth, Wi-Fi, camera, calendar, alarms, storage, usage stats, query-all-packages, write-settings, biometric) are cleaned in plan PR 8.

### Stale text that still names removed features (fix in plan PR 5 / 7 / 8)
- `SystemPrompts`, `PlanningPrompts`, `AliasResolver`, `AutoApprovalPolicy`, `HabitRoutineEngine` routine steps (`READ_NOTIFICATIONS`)
  and `PrivacyPolicyScreen` still mention SMS, calls, WhatsApp, contacts and notifications. The actions are gone from the schema,
  so the validator rejects them, but the prompts still teach them. Plan PR 5 rewrites the action list and prompts.
- `PlanValidator.DATA_PRODUCING_ACTIONS` still lists read-messages/emails.

### Behaviour changes to check on the phone
- Settings is much smaller: OpenRouter key, test connection, fixed model/provider card, dark mode, nav rows.
- Approval-mode / YOLO controls were removed from the Settings UI (YOLO code itself goes in plan PR 6).
- No floating button, no voice, no wake word, no notification reading, no auto-reply, no social screens.
- Weather no longer reads device location; no location is used anywhere (the Memory screen row and prompt line are gone).
- `MediaPlaybackVerifier.awaitVerifiedPlayback` returns false (fails closed) because it relied on notification-listener access.
- The contact-verification action (`VERIFY_CONTACT`) was removed with the contacts permission.
- Morning briefing no longer includes notifications.
