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
  - Platform `BiometricPrompt` only, through its public `Builder(activity)` path on every API:
    `setTitle`, `setSubtitle`, `setNegativeButton(CharSequence, Executor, OnClickListener)`,
    `build()`, then `authenticate(CryptoObject, CancellationSignal, Executor, Callback)`.
    `setAllowedAuthenticators(BIOMETRIC_STRONG)` is called only on API 30+.
  - Diagnostics before prompting: API 30+ calls `BiometricManager.canAuthenticate(BIOMETRIC_STRONG)`
    and refuses specifically for no hardware, no enrollment, only weak biometrics, unavailable
    or a security update that leaves only weak. API 28–29 are **denied** because the platform
    cannot check strength; API 26–27 are denied as unsupported.
  - Both encrypt and decrypt ciphers are built by one helper (`GateCipher`) that applies the
    same AAD. If Keystore refuses `updateAAD` before authentication, the AAD is applied to the
    authenticated cipher returned in `AuthenticationResult.cryptoObject` before `doFinal`.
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
- The direct `BiometricPrompt.Builder` path was verified by compiling `AndroidBiometricGate`
  against the project's `compileSdk 36` SDK stubs in CI (`compileDebugKotlin`, Lint and R8);
  the API references used are the platform ones, not androidx.
- A JVM `GateCipherTest` runs the same cipher helper with a plain software AES-GCM key:
  round trip, changed AAD fails, changed token fails, and a cipher that skipped the helper AAD
  cannot be read back.
- `GateAvailabilityTest` covers the result-code-to-message mapping; `GateSetupPolicyTest`
  covers create-then-decrypt and “never recreate”.
- Logic paths above are unit-tested with the fake; the gate's refusal semantics and the
  invalidation policy are covered on the JVM.

## NOT verified

- **No real fingerprint hardware and no phone run.** The actual prompt, successful
  authentication, Keystore binding, lockout and enrollment-change behaviour cannot be tested
  on CI.
- A successful gate path is not instrumented; runners have no enrolled biometric.
- API 28–29 are denied, so the Builder path is only exercised on API 30+ at runtime; it is
  compiled for all API levels but not run on Android 9.
- The availability diagnostics come from `canAuthenticate`; a real “weak only” sensor and the
  security-update case are not available on CI.
- The `updateAAD`-after-authentication branch is tested with software ciphers, not with the
  Keystore’s refusal (which needs a real device).
- Type, model and provider behaviour are unchanged. The connection test still spends one
  request after the gate allows it.

## Phone test list

1. Fresh install, open Settings for the first time: the prompt appears, the key is created and
   the token is stored; the tab opens. Open Settings again: it prompts again (no cached
   approval), and refusing keeps the tab closed.
2. Add a fingerprint in system settings after the key exists, then try a gated action: it must
   be denied with “Your fingerprints changed…” and nothing may be recreated. Clearing the app's
   data sets it up again.
3. Cancel a prompt, then let it fail/lock out (five bad attempts): every case must deny, the
   plan must not run, and the app must never offer a PIN/pattern/password fallback.
4. No fingerprint enrolled: every gated action is denied with the no-fingerprint message.
5. Only a weak biometric enrolled (if the phone has one): denied with the weak-only message.
6. Complete a task plan: approve with a fingerprint; refusing leaves the plan proposed and not
   consumed.
7. Change the API key and run a connection test: prompt each time; refusing leaves the previous
   key and runs no request.
8. Android 9 (API 28/29): denied with “This Android version can't check that your fingerprint
   is strong…”. Android 8.x (API 26/27): denied as unsupported.
9. Lock the phone and unlock with a PIN/pattern only: gated actions must still deny.

## Existing gaps noticed (not fixed here)

- The Settings key field auto-saves 1 second after typing pauses; the prompt therefore appears
  after the pause, not on the first keystroke. Cancel returns the field to the stored key.
- Per-step confirmation is unchanged; fingerprint is for the whole task/approval and the
  specific entry points above.
- The gate needs a foreground activity; a task started while the app is not visible fails
  closed.
- No recovery from a changed fingerprint except clearing app data, by design.
