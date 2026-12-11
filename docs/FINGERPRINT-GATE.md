# Fingerprint gate

Fresh fingerprint for every action that can cost money, give the agent more power, or do
damage. No PIN, pattern or password fallback.

## Design

- **One interface.** `core/security/BiometricGate.kt`: `suspend fun authorize(reason): GateResult`,
  with `GateResult.Allowed` or `GateResult.Denied(message)`. `runGated` runs a block only for
  `Allowed`. Production code has no boolean approval, no saved "approved" flag and no cache;
  tests use `FakeBiometricGate`.
- **Production gate.** `AndroidBiometricGate`:
  - Android Keystore AES-256-GCM key: `setUserAuthenticationRequired(true)`, per-use
    authentication (`setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` on API 30+;
    `setUserAuthenticationValidityDurationSeconds(-1)` below 30), invalidated by biometric
    enrollment changes (`setInvalidatedByBiometricEnrollment(true)`).
  - The gate decrypts a random 32-byte token with a cipher that is passed to `BiometricPrompt`
    as a `CryptoObject`. `Allowed` only after that decryption succeeds. Device credential is
    never offered.
  - Platform `BiometricPrompt` only. API 26–27 are **denied** with a plain message (Option C).
  - API 36 replaced `BiometricPrompt.PromptInfo` with `BiometricPrompt.Builder` and a different
    `authenticate()` signature; the gate selects the shape the running release has (reflection,
    inside the version check).
  - Cancel, failure, lockout, no enrollment, no foreground activity and any exception are
    `Denied`; nothing falls back.
  - **Changed fingerprints:** the key is invalidated. Gated actions stay denied with:
    "Your fingerprints changed, so I locked this for safety. To set it up again, clear this
    app's data." The gate never deletes or recreates the key, and there is no re-confirm flow.

## What is gated

| Entry point | Where |
|---|---|
| Settings tab, every entry | `MainDashboard` tab click and `ChatScreen` gear → `SettingsViewModel.authorizeSettingsEntry` |
| New agent task | `AgentLoop.submitQuery` (new tasks only; an ASK_USER answer is not gated) |
| Retry a failed task | `AgentLoop.retryRequest` via `launchRetry` |
| Resume a paused plan | `AgentLoop.resumePlan` via `launchRetry` |
| Approve a proposed plan | `AgentLoop.approveProposedPlan`, **before** `claimProposedPlan` |
| Change the provider key | `SettingsViewModel.updateApiKey`, at the debounced save |
| Clear the provider key | `SettingsViewModel.resetProviderCredentialsForReentry` |
| Connection test | `SettingsViewModel.testConnection` and `testAllConfigured` |

A plan task therefore asks twice: once to start the task, once to approve the plan. That is
accepted for now.

**Not gated by fingerprint:** answers to an ASK_USER prompt (the task is already running),
per-step confirmation (still every step), and `AGENT_FOLDER_CREATE` (normal confirmation only).
`CoreActions.GATED_ACTIONS` exists and is enforced in `AgentLoop` before dispatch; it is empty
today because no core action sends, posts, deletes, pays or installs. A future such action must
be added there and is refused without the gate.

## Tests

- `BiometricGateTest`: allowed runs; cancel, failure, lockout, enrollment change and API < 28
  do not run; a second use asks again and a denial there still blocks.
- `GateSetupPolicyTest`: invalidated key is locked in every combination and is never recreated;
  a token without a key is locked.
- `GatedActionEnforcementTest`: empty `GATED_ACTIONS` asks nothing; a gated action refused is a
  `Declined` hard stop; an action outside the set never calls the gate.
- `SettingsViewModelApiKeyTest`: denied gate does not save/clear the key, does not open the
  Settings tab and does not run a connection test.
- Source tripwires: every entry point calls the gate; approval gates before claim;
  `GATED_ACTIONS` is enforced; no `DEVICE_CREDENTIAL` or credential fallback; no boolean or
  saved approval; no key deletion/recreation; `CryptoObject` is used.

## Verified

- CI: unit tests, Lint, instrumented tests on API 26 and 36, R8 release.
- Logic paths above are unit-tested with the fake; the gate's refusal semantics and the
  invalidation policy are covered on the JVM.

## NOT verified

- **No real fingerprint hardware and no phone run.** The actual prompt, successful
  authentication, Keystore binding and lockout behaviour cannot be tested on CI.
- A successful gate path is not instrumented; runners have no enrolled biometric.
- API 28–29 cannot select “strong only” at the platform prompt (the selector exists from API 30);
  the key still needs per-use biometric auth and no device credential is offered, but the
  weak-vs-strong distinction is enforced only by the platform there.
- The API 36 prompt shape and the API 28–35 shape were chosen from the SDK/API reference, not
  run on either release.
- Type, model and provider behaviour are unchanged. The connection test still spends one
  request after the gate allows it.

## Phone test list

1. Fresh install, first task: a fingerprint prompt appears; approving starts the task. Refuse
   the next prompt: nothing runs and a plain message appears.
2. Complete a task plan: approve the plan with a fingerprint. Refuse: the plan stays proposed
   and is not consumed.
3. Open Settings: prompt every time. Refuse: the tab does not open.
4. Change the API key: the prompt appears after typing pauses. Refuse: the old key stays and
   the field returns to it.
5. Clear the unavailable key and run a connection test, each with and without a fingerprint.
6. Lock the phone, then unlock with a PIN/pattern only (no biometric): every gated action must
   be denied; the app must never offer the PIN as a fallback.
7. Add a new fingerprint in system settings, then try a gated action: it must be denied with the
   locked message, and nothing may be recreated. Clear the app's data to set it up again.
8. No fingerprint enrolled on the phone: every gated action is denied with the plain message.
9. Android 8.x (API 26/27): every gated action is denied with the version message.

## Existing gaps noticed (not fixed here)

- The Settings key field auto-saves 1 second after typing pauses; the prompt therefore appears
  after the pause, not on the first keystroke. Cancel returns the field to the stored key.
- Per-step confirmation is unchanged; fingerprint is for the whole task/approval and the
  specific entry points above.
- The gate needs a foreground activity; a task started while the app is not visible fails
  closed.
- No recovery from a changed fingerprint except clearing app data, by design.
