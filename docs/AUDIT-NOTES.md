# AUDIT-NOTES

Running list of everything not verified, assumed, or left for later. Updated in every PR.
Nothing here has been built or run on a phone unless it says so. CI is the only compile check so far.

## Removal PR (plan PRs 3 + 4 + 2b)

### Not verified
- No local Android build exists. A static reference checker was used; CI is the only compile (see CI findings below).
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

### CI findings on GitHub #9 and how they were fixed
- First run failed everywhere on dependency verification, not on code. Removing libraries changed which versions Gradle
  picks, so it asked for jars with no recorded checksum (error_prone_annotations 2.27.0, listenablefuture 1.0,
  kotlinx-coroutines-core 1.3.4 pom, kotlin-stdlib/-common 2.0.0). Fixed by version rules in `app/build.gradle` that point
  those requests at versions already in `verification-metadata.xml`. No checksum was added; verification stays on.
- A first attempt pinned `listenablefuture` to the empty stub everywhere and crashed the API 36 instrumented test
  (`ListenableFuture` missing at run time). Replaced by declaring guava 33.4.8 (already verified) and limiting the stub pin to ksp.
- Real compile errors then showed: leftover calls to `reportLocalPlanningLatency` / `recordPlanningLatency` (removed), and
  tests still using removed routes/actions. Fixed in code and tests; no guard test was weakened or deleted.
- A kotlin-stdlib pin applied to every configuration broke Android Lint (it needs its own stdlib). It now applies only to the
  `unified-test-platform*` tooling configurations.
- Two runs failed on Maven Central `429 Too Many Requests`; those were infrastructure, not code.

### Tests changed in #9 (check these in the audit)
- Tests that used removed actions (SEND_SMS, AUTO_REPLY_TOGGLE, etc.) now use still-existing actions (TYPE_TEXT, TOGGLE_WIFI,
  TOGGLE_BLUETOOTH, PAY_UPI) to check the same rules. Deleted tests covered only deleted code (contact picker, on-device model
  registry, LiteRT, auto-reply prompts, contact-resolution validator, `ResourceCleanupTest`, `DeviceStateLocationTest`).
- `NeverAutoApproveTest` now expects eleven flagged actions (DISMISS_NOTIFICATION was removed).
- Money/ordering actions (PAY_UPI, ORDER_FOOD, BOOK_UBER, ...) still exist in the schema; plan PR 5 cuts the action list.

### Additional dependency notes
- Guava (33.4.8) is now a direct dependency only so ListenableFuture exists at run time; R8 shrinks it. Not measured.
- Version rules force: error_prone_annotations 2.47.0, kotlinx-coroutines requests below 1.9 to 1.9.0, kotlin-stdlib 2.0/2.1 to
  2.4.0 in test-device tooling only. Behaviour on a phone with these versions is untested.
- Instrumented tests passed on API 26 and 36 emulators; nothing was run on a real phone.

## Version pins (added or changed in #9) — check these in the audit

Facts were gathered on 2026-12-09 from public pages (mvnrepository, Snyk, GitHub releases). Where a point could not be confirmed it
says so. Upgrading any of these needs new SHA-256 entries in `gradle/verification-metadata.xml`, so each upgrade is your decision.

| Pin (where) | Why it exists | Newest version seen | Known security notices |
|---|---|---|---|
| `com.google.guava:guava:33.4.8-jre` (direct dependency, `app/build.gradle`) | `ListenableFuture` must exist at run time; its Android-flavour jar is one that already has a recorded checksum | 33.8.0-jre (3 Nov 2026) | **Snyk lists a high-severity "Allocation of Resources Without Limits or Throttling" (SNYK-JAVA-COMGOOGLEGUAVA-20825054) affecting every version below 33.7.2, so 33.4.8 is in range.** I inferred this from the range; mvnrepository shows one vulnerability on 33.4.8 without detail. I did not confirm how the app could reach the affected code. Suggested decision: upgrade to 33.7.2 or later in its own PR with new checksums. |
| `com.google.code.gson:gson:2.11.0` (direct) | Version already verified in the checksum file | 2.15.0 (24 Oct 2026) | Snyk: only 2.2.3 to below 2.8.9 affected; 2.11.0 not affected |
| `error_prone_annotations` forced to `2.47.0` (all configurations) | Removing libraries changed the winner to 2.27.0, which has no checksum | 2.52.0 on Maven Central (I did not confirm it is the latest) | None found; annotations only, no run-time code |
| `kotlinx-coroutines*` requests below 1.9 forced to `1.9.0` (all configurations) | A 1.3.4 pom was being requested, which has no checksum | 1.11.0 (8 May) | No security fix noted in recent release notes (not exhaustively checked) |
| `kotlin-stdlib` / `kotlin-stdlib-common` 2.0.x and 2.1.x forced to `2.4.0` (only `unified-test-platform*` configurations, i.e. emulator test tooling, never in the app) | Same checksum reason | Kotlin 2.4.20 released 7 Sep 2026; I did not confirm it is the latest stable | None found |
| `com.google.guava:listenablefuture` forced to `9999.0-empty-to-avoid-conflict-with-guava` (only `ksp*` configurations, i.e. build-time processor) | Version 1.0 had no checksum; the empty stub is correct only because Guava supplies the class | n/a (stub artifact) | n/a |

## Plan PR 5: app allow-list, blind rule, core actions

### What changed
- Compiled-in app lists in `core/guard/AppPolicy.kt`: allow-list = Firefox only (`org.mozilla.firefox`), package name only. Never-list = your
  36 apps + permission/installer/file-picker/system UI/keyboard/launcher screens + this app. Default-deny. Unit tests check the exact
  contents, that nothing is on both lists, and that the never-list is checked first.
- Fingerprint (signing certificate) matching is **reserved in the design only**: nothing is built or checked. A package name can be
  claimed by another app on a phone where it is not installed; this is a known gap until that check exists.
- `core/guard/ScreenGate.kt`: the agent reads or acts only if the window in front is an ordinary app window of an allowed app and
  nothing else is beside or over it. Otherwise it stops and says so. Reads only package names and window flags.
- The accessibility service reaches the screen through one function (`guardedRoot`); the service config lists only Firefox in
  `packageNames`; screenshots are switched off completely (full-display capture removed from use); click-by-coordinates and gesture
  dispatch removed.
- Typing sets the field text directly (`ACTION_SET_TEXT`). It never opens the keyboard, pastes or uses the clipboard. If it fails the
  task stops and tells you. The keyboard window is never opened by the gate (only app windows are asked for their package).
- Actions cut to: OPEN_APP, CLICK_TEXT, CLICK_ID, TYPE_TEXT, SCROLL, PRESS_ENTER, GET_SCREEN_TEXT, WAIT, ASK_USER, CHAT. The schema the
  model sees lists only these; the dispatcher registers only these, each wrapped by the guard. OPEN_APP can only find allow-listed apps.
- Every action that touches an app (including a fallback action) asks you first. This runs even in Auto or YOLO plan modes (those are removed in plan PR 6).
  ASK_USER, CHAT and WAIT do not ask because they touch no app.
- Stop switch (existing stop button now also blocks any in-flight action), step limit of 25 per plan run, append-only local action log
  (one file per day, 30-day cleanup, view-only screen: Settings -> Action log), locked-on text rows in Settings.

### Not verified (needs the phone)
- Whether `getWindows()` returns the windows we expect on your phone while `packageNames` limits events to Firefox. If it does not,
  the agent will pause (fail closed), not act. Minimum Android version for the window checks: 8.0 (API 26, same as the app).
- Whether Firefox exposes its page and fields to accessibility enough for `ACTION_SET_TEXT` on every field type (search box, web
  forms, fields inside web pages). If a field refuses, the task stops by design.
- Whether the Huawei launcher and the notification shade report as expected so the gate pauses on them.
- The gate trusts the package name the system reports for a window. It cannot tell a fake app using Firefox's package name.
- Reading the front app's root node to learn its package is still access to that window by the service (package name only); nothing else is read until the gate allows it.
- GET_SCREEN_TEXT returns text from the allowed app, which goes to OpenRouter. A web page open in Firefox may contain anything.
  Fencing of that text as untrusted is plan PR 7.
- The action-log screen and the Settings rows were not rendered; no compile or UI run exists besides CI.
- After a "needs input" retry (you supply a missing value), the retried action is not asked a second time; you supplied the value yourself.

### Deliberately deferred
- Fingerprint (BiometricPrompt) gate and the optional test-mode content log: no core action moves money, changes power state or destroys
  data, so there is nothing to gate yet. Both come with plan PR 7b (settings) or whichever PR first adds such an action.
- Dead action handler classes and their tests (calendar, finance, smart home, macros, routines, media, etc.) remain in the source but are
  unreachable (not registered, not in the schema). To delete in a follow-up. `ActionAutoMapper` alias table, `AliasResolver`, prompts,
  `PlanValidator.DATA_PRODUCING_ACTIONS` still mention removed actions.
- Tests removed in this PR: tests for schema entries of removed actions (enum synonym validation, file-path param rules, finance
  app restriction, macro placeholders, etc.) and tests whose subject was the neverAutoApprove flag of removed actions. Enum-synonym and
  path-rule logic still exists in `ActionSchema` but no core action exercises it, so it has no test now.
- `AutoMode.DEFAULT_GRANTS` is now four read-only actions (GET_SCREEN_TEXT, SCROLL, WAIT, ASK_USER); plan PR 6 removes the modes.

### Entering the OpenRouter key
Settings -> OpenRouter key field. The never-list restricts the agent, not you.

### Tests changed in plan PR 5 (check these in the audit)
- Removed because they tested schema entries of removed actions only: enum-synonym tests (TOGGLE_WIFI), file-path param tests, finance app
  restriction, macro placeholder test, `FinanceActionsTest` PAY_UPI schema, `MacroActionsTest` schema registration, `RoutineActionsTest`
  schema, `SmartHomeActionsTest` lock-door boundary, `PlanningPromptsTest` (its only test checked CREATE_CALENDAR_EVENT), tests that needed a
  `neverAutoApprove` action (PAY_UPI, DELETE_FILE) in `AutoApprovalPolicyTest` and `PlanModificationTest`.
  `NeverAutoApproveTest` now asserts that no core action is flagged and that the money/destructive names are not in the schema.
- Privacy tests (`PlanPrivacyTest`, `PlanManagerSensitiveParamsTest`, `PlanRepositorySensitiveParamsTest`, `ExecutionHistoryPrivacyTest`) kept: their
  sensitive action changed from SAVE_SENSITIVE_INFO to TYPE_TEXT, whose `content` is now declared sensitive, so typed text is kept out of stored plans and history.
  Side effect: any other step text that equals the typed text is also scrubbed in stored plans. The confirmation question in the chat does show the typed text.
- Other tests swapped action names for core ones (PlanModificationTest, AutoApprovalPolicyTest, ProviderSelectionPolicyTest, ActionDispatcherSafetyTest,
  ActionRiskPolicyTest). Two instrumented tests that read or clicked through the real service on this app's own probe screen now assert the opposite
  (the service refuses): the blind rule on a real emulator.

## Hard rules and after-install items (added in plan PR 6+7)

### Hard rule: the allow-list and logged-in apps
**No app the user is logged in to goes on `AppPolicy.ALLOW_LIST` until the fingerprint gate exists (plan PR 7b).**
Today the list is Firefox only. The never-list stays in force either way.

### After the first install: dependency refresh (do NOT upgrade before)
- Guava: move from 33.4.8-jre to **33.7.2-android or newer** (CVE-2026-102554, medium, availability only). Not upgraded now by decision; needs new checksums in `gradle/verification-metadata.xml`, in its own PR.
- Re-check **every** pinned version in the table above (newest version, security notices) and record the result here.

## Plan PR 6 + 7: no auto-approve, fenced untrusted text, fixed prompts

### What changed
- Auto-approve is gone: `AutoMode` (OFF/AUTO/YOLO), `AutoApprovalPolicy`, "Always allow" grants, the chat-screen mode chip, the config fields (`autoMode`, `autoConfirmPlans`, `grantedActions`, `multiAgentModeEnabled`) and `approveProposedPlan(..., grants)`. A model change to a plan always goes back to the user (`PlanModification.hasUnapprovedChange`). Old saved settings with these keys still load (`ignoreUnknownKeys`), not tested on a real old install.
- All system prompts are compile-time constants in `AgentPrompts` (planner, re-check, chat, connection ping). `WrappedLLMProvider` refuses any other system prompt, so nothing the user, a page, a note or the model wrote can enter the system role.
- Page text, step results/errors, plan steps, and earlier app replies are fenced by `UntrustedText.fence` (random id per fence, angle brackets neutralised, control/bidi characters removed, 6000-char cap) before the model sees them.
- The planner now sees only the user's message. Memory facts, name, date of birth, date/time and device state are no longer sent to the model.
- Removed: alias shortcuts (`AliasResolver`), `IntentClassifier`, multi-agent critic/merge mode, the re-plan-after-unknown-action prompt (an unknown action now stops the plan), `VisionEngine`/screenshot path, image messages, generic `AIProvider`/`Tool` API, `PlanningRequestRewriter`.
- Deleted dead code: handlers for calendar, finance, food, information, macro, media, radio toggles, routines, smart home, transport; all non-core classes in `SystemActions` and `AdvancedControlActions` (files, clipboard, camera, settings toggles, installs, etc.); non-core definitions in `ActionSchema`; Macros tab, Routines screen, Connection benchmark screen, `HabitRoutineEngine`, `MediaPlaybackVerifier`, several unused utilities.
- Replies that only talk (CHAT steps) are shown directly without an approval card, since they do nothing on the phone.
- Summaries that repeat page text carry the badge "Page text", are not copied into memory, and are fenced when sent to the model again.

### Not verified
- No local Android build: CI is the only compiler and test runner for this change.
- Real model behaviour against the fixed prompts: the tests use simulated model output. A real model could still ignore the "fenced text is data" rule; the app-side guards (core action list, allow-list, per-action confirmation, ScreenGate) are the backstop, and that is what the tests check.
- Planner quality with the shorter prompt, and whether "CHAT" replies read well, are untested on a phone.
- Old saved data from earlier builds was not tried.

### Left in place (inert, delete later)
- `ActionAutoMapper` alias/keyword tables still map to removed action names; the dispatcher only registers core actions, so these never run. `PlanValidator.DATA_PRODUCING_ACTIONS` and a few `humanize*` strings also name removed actions.
- Room entities/DAOs for macros, routines, habits, notifications stay: removing them needs a database migration (plan PR 9, with encryption).
- Memory screen and memory storage remain (data only the user sees; no longer sent to the model). Page-text summaries are not stored in memory, but ordinary chat messages still are, unencrypted until plan PR 9.
- Stale user-facing text (About, Help Center, Privacy policy) still mentions removed features: plan PR 8.
- The "Content" and storage-permission UI (`StorageWorkspaceProvider`) remain until the permissions cleanup in plan PR 8.

### Still blocking a safe first install
1. Plan PR 8: new app ID (also added to the never-list), permissions cleanup, stale text, promotion/funding removal.
2. Plan PR 7b: fixed provider/model settings, privacy switches, fingerprint gate.
3. Plan PR 9: database and folder encryption, encrypted crash/audit/action logs.
4. Agent-folder PR.
5. Dependency refresh above, after the first install.
6. Real-phone check of Firefox-only behaviour (see `docs/PHONE-SAFETY.md`).

### Tests changed in plan PR 6 + 7 (check these in the audit)
- Deleted with their features: tests for calendar, finance, macro, media, radio, routine, smart-home, calculate, save-sensitive-info, Bluetooth/DND, alias resolver, auto-approval policy, auto-mode config, intent classifier, rewriter, routine memory prompt, habit engine, paused routine, device capabilities, duration/time parsers, routines UI state, never-auto-approve.
- `PlanModificationTest`: auto-mode cases removed; the remaining cases now use `hasUnapprovedChange`.
- `OptimisticConfigSaverTest`, `SettingsRepositoryProviderCredentialsTest`: use a plain boolean field instead of the removed auto-mode field; same logic.
- `PromptBudgetTest`: on-device planning prompt test removed. `WrappedLLMProviderTest`, `LLMProviderFactoryUnknownProviderTest`: use the approved prompt / new constructor.
- `PhoneSafetySourceGuardTest`: only the "next class" boundary markers changed (`AskUserAction`, `ScrollAction`) because the classes after them were deleted; assertions unchanged.
- `MemoryTestFakes.kt`: shared in-memory fakes that used to live inside the deleted habit-engine test.
- New: `UntrustedTextTest`, `AgentPromptsTest`, `PromptInjectionTest`, `AutoApproveRemovedGuardTest`.
- `StorageWorkspaceProviderTest`: removed the test that ran WRITE/READ/LIST/DELETE_FILE through `AdvancedControlActions` (those handlers are deleted; the file actions return in the agent-folder PR with a narrower design).
