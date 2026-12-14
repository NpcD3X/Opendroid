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
    authentication (`setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`), invalidated by
    biometric enrollment changes (`setInvalidatedByBiometricEnrollment(true)`).
  - The gate decrypts a random 32-byte token with a cipher that is passed to `BiometricPrompt`
    as a `CryptoObject`. `Allowed` only after that decryption succeeds. Device credential is
    never offered.
  - Platform `BiometricPrompt` only, through its public `Builder(activity)` path on every API:
    `setTitle`, `setSubtitle`, `setNegativeButton(CharSequence, Executor, OnClickListener)`,
    `setAllowedAuthenticators(BIOMETRIC_STRONG)`, `build()`, then
    `authenticate(CryptoObject, CancellationSignal, Executor, Callback)`.
  - **Minimum Android version: 11 (API 30)** (`AndroidBiometricGate.MIN_API = 30`). Only from API 30
    can the strength of the fingerprint be checked and required. Android 10 and older are denied
    with a plain message, so on those phones every gated action (new task, Settings, key changes)
    is refused.
  - Diagnostics before prompting: `BiometricManager.canAuthenticate(BIOMETRIC_STRONG)` refuses
    specifically for no hardware, no enrollment, only weak biometrics, unavailable or a security
    update that leaves only weak.
  - Both encrypt and decrypt ciphers are built by one helper (`GateCipher`) with no AAD.
    The protection is the key's per-use fingerprint requirement and enrollment invalidation;
    AAD is not used.
  - Cancel, failure, lockout, no enrollment, no foreground activity, a timeout and any exception
    are `Denied`; nothing falls back.
  - **Changed fingerprints:** the key is invalidated. Gated actions stay denied with:
    "Your fingerprints changed, so I locked this for safety. To set it up again, clear this
    app's data." The gate never deletes or recreates the key, and there is no re-confirm flow.
  - **Only two things lock the gate:** `KeyPermanentlyInvalidatedException` and
    `UnrecoverableKeyException` (also as a wrapped cause), plus the policy case of a stored token
    without its key. Any other Keystore failure is a temporary denial: "The phone's secure storage
    had a temporary problem. Please try again in a moment." That message never tells the user to
    clear data (`GateSupport.kt`). After **3 such denials in a row** the message also says "If it
    keeps happening, clearing this app's data resets it." The count is in memory only and resets
    on any other outcome (success, cancel, lock, timeout) and when the app restarts.
  - **Timeout:** calls run one at a time (`TimedGate`). A call that has not finished after 60
    seconds is cancelled (which closes its prompt) and denied, so a hung prompt cannot block
    later gated actions.
  - **Which activity:** `GateActivityProvider` is attached in `MainActivity.onResume` and detached
    in `onPause`/`onDestroy`, and only if it is still the current one. A gated action while the app
    is in the background is denied with "Open the app and try again".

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

**Order around the gate (`AgentLoop`):** the gate runs first and only an `Allowed` result
cancels the task being replaced (new task, retry, resume) or claims the proposal (approve). A
denied or cancelled prompt changes nothing: the running task keeps running and the proposal stays
proposed. The typed message of a new task is saved to the chat before the gate, so a denial does
not lose the text. A second tap on Approve while its prompt is open does nothing.

**Not gated by fingerprint:** answers to an ASK_USER prompt (the task is already running),
and the Stop button (one tap, never a fingerprint). There is no per-step confirmation and no typed yes/no: the one fingerprint on the plan card approves exactly the steps shown (see "Plan approval").
`CoreActions.GATED_ACTIONS` exists and is enforced in `AgentLoop` before dispatch; it is empty
today because no core action sends, posts, deletes, pays or installs. A future such action must
be added there and is refused without the gate.

## Plan approval (build/phone-test-fixes)

- The plan card lists every step: action, target and every value in full. A value over 500
  characters is refused when the plan is built, before any card. Hidden characters show as markers.
- When the fingerprint says Allowed, the app stores a SHA-256 of the ordered steps (action and
  parameters, length-prefixed). The hash is stored only after Allowed and the claim of the plan.
- Before every step the live plan must match. Any change (Plan-tab edit, reorder, model
  re-evaluation, database change) stops the run before the step, runs nothing, and returns to plan
  approval with a plain message. Step results (page text) are only results; they are never copied into a step.
- An approval is for one run and expires after 10 minutes unused. App killed, reboot, screen lock
  or lost screen: the run is STOPPED and is never resumed silently. A plan still RUNNING at app start
  becomes STOPPED.
- Typed "yes" or "no", or page text saying "reply yes", approves and declines nothing. ASK_USER and CHAT end
  the plan; the answer starts a new plan with its own fingerprint.
- Cancel leaves the plan proposed, a double tap on Approve gives one prompt, a changed fingerprint locks the
  gate, the prompt times out after 60 s.

## Tests

- `BiometricGateTest`: allowed runs; cancel, failure, lockout, enrollment change and an
  unsupported API do not run; a second use asks again and a denial there still blocks.
- `GateSetupPolicyTest`: invalidated key is locked in every combination and is never recreated;
  a token without a key is locked.
- `GatedActionEnforcementTest`: empty `GATED_ACTIONS` asks nothing; a gated action refused is a
  `Declined` hard stop; an action outside the set never calls the gate.
- `SettingsViewModelApiKeyTest`: denied gate does not save/clear the key, does not open the
  Settings tab and does not run a connection test.
- `GateSupportTest`: only the two lock exceptions lock (also wrapped); everything else is "try
  again" and never mentions clearing data; a hung call is denied after the timeout, is cancelled
  and does not block the next call; calls never overlap.
- `TryAgainTrackerTest`: the first two "try again" denials are unchanged, the third and later carry
  the clear-data hint, a success or any other outcome resets the count, a new tracker starts at 0.
- `GateActivityProviderTest`: attach/detach, and an old instance never clears a newer one.
- `GateFlowTest`: single-flight (second start does nothing, stale release is harmless); the gate
  runs before the old task is cancelled.
- `GateOrderGuardTest`: source order in `AgentLoop` (gate before cancel, message saved before the
  gate, approve takes the slot first and claims before cancelling).
- Source tripwires: every entry point calls the gate; approval gates before claim;
  `GATED_ACTIONS` is enforced; no `DEVICE_CREDENTIAL` or credential fallback; no boolean or
  saved approval; no key deletion/recreation; `CryptoObject` is used.

## Verified

- CI: unit tests, Lint, instrumented tests on API 26 and 36, R8 release.
- The direct `BiometricPrompt.Builder` path was verified by compiling `AndroidBiometricGate`
  against the project's `compileSdk 36` SDK stubs in CI (`compileDebugKotlin`, Lint and R8);
  the API references used are the platform ones, not androidx.
- A JVM `GateCipherTest` runs the same cipher helper with a plain software AES-GCM key:
  encrypt/decrypt round trip works and a changed token fails.
- `GateAvailabilityTest` covers the result-code-to-message mapping; `GateSetupPolicyTest`
  covers create-then-decrypt and “never recreate”.
- Logic paths above are unit-tested with the fake; the gate's refusal semantics and the
  invalidation policy are covered on the JVM.

## NOT verified

- **No real fingerprint hardware and no phone run.** The actual prompt, successful
  authentication, Keystore binding, lockout and enrollment-change behaviour cannot be tested
  on CI.
- A successful gate path is not instrumented; runners have no enrolled biometric.
- Android 10 and older are denied (minimum API 30); nothing was run on them.
- **No `AgentLoop` run.** The order around the gate (gate before cancel, saved message, single
  Approve prompt) is pinned by source tripwires and by tests of the pieces it uses, not by running
  `AgentLoop` itself.
- The 60 second timeout and the onResume/onPause attachment are tested on the JVM only in their
  helpers; whether the system prompt stays attached while the activity is resumed was not seen
  on a device.
- The availability diagnostics come from `canAuthenticate`; a real “weak only” sensor and the
  security-update case are not available on CI.
- The cipher helper is tested with software AES-GCM, not with the Keystore-bound cipher on a
  device.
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
8. Android 10 or older (API 29 and below): denied with “This phone's Android version can't confirm
   with a fingerprint…”.
9. Lock the phone and unlock with a PIN/pattern only: gated actions must still deny.
10. Start a task and press Home while the prompt is up, then open the app again: the action is
    denied and the next one prompts normally. Leave a prompt untouched for a minute: it closes and
    the next gated action prompts normally.
11. While a task is running, start another and cancel its prompt: the first task keeps running.
    Tap Approve twice quickly on a proposed plan: only one prompt appears.
12. Type a task and cancel the prompt: your text stays in the chat.
13. Ask for a step whose text is longer than 500 characters (for example a long note to the agent
    folder): the step must be refused with "too long for me to show you in full, so I won't do
    it", and no card appears.
14. A card for text with hidden direction or zero-width characters shows markers such as
    `[U+202E]` instead of reordered or invisible text.

## Existing gaps noticed (not fixed here)

- The Settings key field auto-saves 1 second after typing pauses; the prompt therefore appears
  after the pause, not on the first keystroke. Cancel returns the field to the stored key. (Audit
  item 7, left open.)
- The per-step "Allow this step?" confirmation was removed (build/phone-test-fixes); the fingerprint on the plan is the only approval.
- The gate needs a foreground activity; a task started while the app is not visible fails
  closed.
- No recovery from a changed fingerprint except clearing app data, by design.
