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

## Merged since the last update: #13, #15, #16, #17 (updated 2026-12-12)

Numbers are GitHub numbers. Nothing below has been run on a phone. CI (unit tests, Lint, instrumented tests on API 26 and 36, R8 release build) is the only compiler and test runner, and the emulators have no enrolled fingerprint.

### #13 Agent folder (list, read, create)
**Checked (JVM tests, CI green):** name rules (ASCII, `.txt`/`.md`, no leading dot, no `..`, no look-alikes), canonical direct-child check, symlink refusal on list/read/create, no overwrite (`CREATE_NEW` at the time, now temp file + move, see audit finding 11), 64 KB / 100 files / 5 MB caps, strict UTF-8 read, control characters refused on create, refusals are hard stops (`Declined`), `content` is a sensitive param (stored plans and history keep only name + size), the action log holds name and size only, results are fenced as "file text", source tripwires keep other code from opening the folder.
**NOT verified:** any run on a phone (real `filesDir`, real file system, f2fs/ext4 behaviour); the model's behaviour with the three actions; that the confirmation card reads well.
**Open gaps:**
- Stored text is unencrypted until plan PR 9.
- Bidi and zero-width characters are accepted on create (they are fenced on read, so this only affects what the user sees in the file).
- A check-then-open gap between `resolve()` and the open remains (the folder is app-private, so only the app itself could race it). Low.
- `AGENT_FOLDER_CREATE` is labelled `ActionRisk.REVERSIBLE` although the agent cannot delete or undo it (audit item 13, left open).
- `ReEvaluationEngine` labels the whole outcomes block "file text" when any step is an `AGENT_FOLDER_READ`, even if the block also holds page text. Label only (audit item 14, left open).
- The #13 description said the approval card names only the file. The card in fact showed every parameter, cut to 60 characters (audit item 2). Fixed in the audit-fix PR; `docs/AGENT-FOLDER.md` corrected.

### #15 Fingerprint gate
**Checked (JVM tests, CI green):** the gate interface and `GateResult`, the setup policy (key/token combinations, never recreated), the cipher helper with a software key (round trip, changed token fails), availability message mapping, every entry point calls the gate (source tripwires), approval gates before the proposal is claimed, `GATED_ACTIONS` enforcement (empty today), Settings/key/connection-test flows with a fake gate, no `DEVICE_CREDENTIAL`, no key deletion, no reflection. The two bugs found by hand (reflection call to a non-existent API, AAD mismatch) are fixed and pinned by tripwires.
**NOT verified:** everything that needs hardware: the real prompt, a successful authentication, Keystore binding, lockout, enrolling a new fingerprint after the key exists, "weak only" sensors, the security-update case, behaviour on Android 10 and older (denied), whether the system prompt stays attached while `MainActivity` is resumed.
**Independent audit of #17's code (read-only, 2026-12-12), findings and status:**

| # | Finding | Status |
|---|---|---|
| 1 | Running task cancelled before the gate (retry, resume, approve); two Approve taps queue two prompts | Fixed in the audit-fix PR: gate first, cancel only after `Allowed`; second tap does nothing (`SingleFlight`) |
| 2 | Confirmation card cut every value to 60 characters (text up to 64 KB approved unseen) | Fixed: full value up to 500 characters, then "[N more characters not shown]"; line breaks shown as a symbol |
| 3 | `MIN_API = 28` but API 28-29 always denied (strength unchecked) | Fixed: `MIN_API = 30`, dead branches removed, docs agree. Android 10 and older cannot use the gate, so on them every gated action is refused |
| 4 | Any Keystore exception showed "clear this app's data" | Fixed: only `KeyPermanentlyInvalidatedException` / `UnrecoverableKeyException` (also as a cause) lock; everything else says "try again" |
| 5 | `GateActivityProvider` set in `onCreate`, cleared in `onDestroy`, even for a stopped activity | Fixed: attach in `onResume`, detach in `onPause`/`onDestroy`, only if still current |
| 6 | No timeout; a prompt that never returns blocks later gated actions | Fixed: 60 s per call, then cancelled and denied (fail closed) |
| 7 | Settings key field prompts 1 s after typing stops and a denial reverts the typed key | **Open** (skipped by decision) |
| 8 | A denied start prompt dropped the typed message | Fixed: the message is saved to the chat before the gate (memory storage still happens after it) |
| 9 | Raw model-supplied file name written to the action log | Fixed: only a valid name is logged, anything else as "(invalid name, N characters)" |
| 10 | 100-file limit counted files that `list()` hides | Fixed by making the limit count exactly what `list()` shows (the 5 MB total still counts every file) |
| 11 | Non-atomic create could leave a truncated file that blocks the name | Fixed: hidden temp file, flush, move without replace; stale temp files cleaned on the next create |
| 12 | Content unencrypted; bidi/zero-width characters accepted | **Open** (plan PR 9; skipped by decision) |
| 13 | `AGENT_FOLDER_CREATE` risk label `REVERSIBLE` | **Open** (skipped by decision) |
| 14 | "file text" label covers a mixed outcomes block | **Open** (skipped by decision) |

**Open gaps, new or left by the fixes:**
- The gate order in `AgentLoop` is pinned by source tripwires (`GateOrderGuardTest`) and by tests of the helpers it uses, not by running `AgentLoop`; no test builds an `AgentLoop`.
- A stored token that no longer decrypts (tampering, or a corrupted preferences file) is now a "try again" denial, not a lock, so it would repeat forever; clearing the app's data is the only way out, and the message does not say so. Needs a decision (a bounded retry count, or a separate message).
- The 60 s timeout, the `onResume`/`onPause` attachment and the new Android 11 minimum are untested on a device. If the system prompt pauses the activity on some phone, the prompt itself is unaffected (the activity is captured when it starts), but a second call during that moment would be denied with "Open the app and try again".
- A new-task request still pins `_activeTaskSessionId` to the new chat before the gate; if the prompt is then denied while an older task runs in another chat, that pin stays (the old task writes to its own session id, so no message is misattributed, but the "active chat" indicator may differ).
- Gate-pending jobs are cancelled at once by a newer request; a running task is only cancelled after the newer request passes its gate. This is intended and should be walked through on the phone (test list items 10-12 in `docs/FINGERPRINT-GATE.md`).
- `Files.move` without options (used for the atomic create) was not run on Android storage. If a phone's file system rejects it, creating a file fails with "I couldn't create that file" and nothing is written; it never overwrites.

### #16 Page-text scrub
**Checked (JVM tests, CI green):** a `GET_SCREEN_TEXT` result is stored in the plan row and task history only as `Page text: <n> characters`; the action log has no page text; the in-memory result still reaches the re-check, fenced as untrusted; the page text is added to the redaction secrets so later echoes are scrubbed.
**NOT verified:** a full run (AgentLoop + Room together; the plan row, history and sanitizer are tested through their own classes); what Firefox returns on a real page; whether a page text echoed by the model in a different form (rephrased, split) escapes the scrub; whether the chat summary (still shown with the `Page text` badge) should also be shortened.
**Open gaps:** the chat message itself still holds the page text on screen and in the chat database (unencrypted until plan PR 9); the scrub is exact-string based and cannot catch paraphrases.

### #17 Plan PR 8: new app id, permissions cleanup, text
**Checked (JVM tests, CI green):** applicationId `com.npcd3x.opendroid` in `app/build.gradle` (namespace stays `com.opendroid.ai`, the code package); the new id is on the never-list next to the two old ids (`AppPolicyTest`); the exact manifest permission set (INTERNET, ACCESS_NETWORK_STATE, FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE, USE_BIOMETRIC, POST_NOTIFICATIONS, BIND_ACCESSIBILITY_SERVICE), Firefox-only `<queries>`, no all-packages permission, exact network host list and cleartext off, exact dependency list, exact allow-list and never-list hash (`SecuritySurfaceTripwireTest`). Read-only app-id sweep: no hard-coded old id remains in code, manifest, accessibility config, proguard rules or workflows; tests `TargetAppGuardTest` and `ScreenGateTest` now also cover the new id.
**NOT verified:** that the APK installs next to an older build on a phone, that Firefox is visible through `<queries>`, that the About/Help/Privacy/Terms text is accurate to the running app, the foreground-service behaviour with the reduced permissions, first-run flow with the smaller permission set.
**Open gaps:**
- `MainActivity` and `Navigation.kt` still check `RECORD_AUDIO` before starting `OpenDroidService`. The permission is no longer declared, so the check is always false (inert). Remove with the service cleanup.
- The Permissions screen listed cards for permissions that no longer exist; fixed in #18 (only Notifications and Accessibility). `StorageWorkspaceProvider` and its custom-folder code remain; the screen can no longer set a custom folder, an older saved choice would still apply. Remove in plan PR 9.
- Old release notes (`RELEASE.md`, `docs/RELEASE.md`) keep the old package id on purpose, each line now marked "old id".
- **Decision for you:** `website/about.html` and `website/contributor.html` still link to `JMAN730/opendroid` (GitHub, releases, GitHub Pages) and a Product Hunt badge. They are the upstream project's links, not package strings; left untouched.
- `docs/INSTALL-CHECKLIST.md` now says Android 11 or newer is needed (the gate minimum).

## Never-list: file managers (build/never-list-files, 2026-12-12)

- **Already on the list before this change:** `com.google.android.documentsui` (the Android file picker, asked for by the owner), `com.android.documentsui`, `com.huawei.android.launcher`, `com.android.launcher3`. Nothing was needed for those.
- **Added (3, list now 50):** `com.huawei.hmos.files` (HarmonyOS Files, name given by the owner, plausible but not confirmed on a device), `com.huawei.filemanager` (older Huawei file manager, name given by the owner, **unsure** it is still used), `com.huawei.hidisk` (the Files app on EMUI, **fairly sure**). An extra name on a never-list is harmless.
- **Unsure / not added:** the HarmonyOS launcher package (could be `com.huawei.android.launcher` as already listed, or a newer HarmonyOS name I do not know), Huawei Settings and Phone Manager (`com.huawei.systemmanager`), Files by Google (`com.google.android.apps.nbu.files`), the Downloads UI (`com.android.providers.downloads.ui`). Add them if they exist on the owner's phone: check with Settings > Apps, or `adb shell pm list packages | grep -i huawei`.
- **Tests changed on purpose:** `AppPolicyTest` (the three names added to the expected system-screen list, so "never-list holds nothing else" still checks the exact set) and `SecuritySurfaceTripwireTest` (size 47 to 50, SHA-256 of the sorted list `6e06e0b9...` to `84a74087...`). The hash method was first run on the old list and reproduced the old value.
- **NOT verified:** the package names on a real Huawei phone; that the agent is stopped when those apps are in front (covered by the generic never-list test, not run on a phone).

## Final tightening (build/final-tightening, 2026-12-12)

- **Long values are refused, not cut off.** If any value of a step is longer than 500 characters, the step is refused before the "Allow this step?" card, with "The value of "<name>" is too long for me to show you in full, so I won't do it." (a hard stop, like other refusals). The cut-off view in `confirmValue` stays only as a second line of defence. This also means a TYPE_TEXT or AGENT_FOLDER_CREATE text over 500 characters cannot be done at all; the 64 KB file limit still applies to shorter ones. Tested for TYPE_TEXT and AGENT_FOLDER_CREATE (`ConfirmationLimitsTest`); the call in `AgentLoop` is pinned by a source tripwire, not by running `AgentLoop`.
- **Bidi and zero-width characters are shown as markers** (`[U+202E]` and similar: U+00AD, U+061C, U+180E, U+200B-200F, U+202A-202E, U+2060-2064, U+2066-2069, U+FEFF) in values, parameter names and the step description on the card. Other invisible or look-alike characters (for example other space characters or homoglyphs) are NOT marked. The same characters are still accepted when the agent folder file is created (audit item 12 stays open).
- **Clear-data hint after 3 "try again" denials in a row** (`TryAgainTracker`, in memory, reset by any other outcome and by a restart). Only the exact "try again" message counts. A tampered or corrupted token still loops on "try again"; the hint now tells the user the way out, but whether a bounded retry or a separate message is better is still a decision.
- **NOT verified:** no phone run; how the markers look in the chat bubble on a real device; whether the hint appears at a sensible moment with a real Keystore failure (none could be provoked on CI).

## Page text no longer saved in the chat table (build/no-page-text-in-chat, 2026-12-12)

- **Change:** the `Page text` summary is shown live (memory only) and the conversations table gets only `Page text read: N characters`. See `docs/PAGE-TEXT-SCRUB.md`, last section. This closes the open gap noted under #16 (the chat message holding page text in the chat database).
- **Checked (JVM, real in-memory Room):** the table never contains the text; the chat shows the full text while the user stays; switching chat, new chat, clear, clear-all drop the live text; other messages unaffected; the merge helper; a source tripwire that the agent uses only the live path for this badge.
- **What the user loses:** page text can no longer be read again after leaving the chat or restarting the app.
- **NOT verified:** how it looks on the phone; behaviour with a real long task; the `AgentLoop` path is pinned by a source check, not run.
- **Open gaps:** `File text` summaries remain stored in full; live text also exists in the agent's "speaking" state and the spoken output while it is spoken; the live text survives a bottom-tab change (it is dropped only on chat switch, clear or restart); edit-and-resend deleting messages leaves their live text in memory until the next drop (invisible, memory only).

## Phone test fixes (build/phone-test-fixes, 2026-12-14)

- **What changed:** see the PR description (six commits, one per section). One fingerprint on the plan is the only approval; typed yes/no was removed. Approval is bound to a hash of the steps and checked before every step. The screen guard pauses (60 s) instead of stopping. Every end of a run resets state. Macro button removed. Routing and parse failures retried once with a fixed failure sentence. New SEARCH action with limits (12 searches, 30 steps, page text 1,500 tokens per page and 8,000 per task).
- **Macro replay:** none. `ActionSequenceExecutor.execute` and `ProceduralMemory.getMacro` have no callers; the function is dead code left in place; tables untouched.
- **The 8:54 "PAGE TEXT" message:** an ASK_USER step whose result was the user's own typed answer, badged by `speakAndSaveSummary`. The badge now only counts steps that read a page or a file. The agent cannot read OpenDroid's own screen (never-list, ScreenGate, `guardedRoot` package check, service config lists Firefox only).
- **Dead or rarely used now:** `executeSimpleQuery`, the `pendingUserInput` machinery, `reEvalEngine` / `parkedForApproval` paths. Left in place.
- **Paused state display:** the chat line shows "Paused: ..." through `ExecutingPlan`; the Plan tab stays RUNNING while paused. The foreground notification is a fixed text and has no run state.
- **Kept on purpose:** the "Start a new task" fingerprint gate. A typed message during a run still starts a new task (after fingerprint) and cancels the old run.
- **Pause risk:** while paused the user can change the Firefox page; on resume the next step acts on whatever Firefox shows. Locks and screen-off stop the run instead of pausing it.
- **Guesses, NOT verified on a phone:** the Firefox field hint strings ("Search or enter address", "Search"); the 2.5 s wait after Enter; cookie, first-run and error-page detection are text heuristics and can give false positives or miss; the second try taps the field text first.
- **SEARCH field finding (follow-up commit):** each try goes hint field, then the one focused editable node, then a tap on the address bar and the focused node again; then it stops with a plain message. The view ids `org.mozilla.firefox:id/mozac_browser_toolbar_url_view` and `..._edit_url_view`, and the descriptions "address bar" / "search or enter address", are **unverified on a phone** (they come from Firefox's component library naming, not from a device). If Firefox changes them SEARCH stops cleanly with "I could not find Firefox's search field". Tested with fake nodes only (`AddressBarTest`). Nothing is read outside the Firefox window; the focused field must be the only one.
- **Memory only:** an approval lives in memory. A paused-for-retry run keeps it only until the app dies; after that the run is STOPPED.
- **Numbers chosen:** 12 searches (ten asked for plus two spare), 30 steps (15 used by 10 searches with open, wait and summary), page text 1,500 tokens per page (about 4,500 characters), 8,000 per task.
- **Tests changed on purpose:** `PlanApprovalSummaryTest` (rewritten for the new card), `ConfirmationLimitsTest` (card tests replaced by plan-level refusal), `GateOrderGuardTest` (new end marker, hash stored only after Allowed), `FingerprintEntryPointGuardTest`, `PhoneSafetySourceGuardTest` (confirm-count test replaced by verify-before-dispatch), `CoreActionsTest` (comment only), `ActionGuardTest` (fast ScreenWait, limit 30). Deleted with their feature: `ConfirmationReplyTest`, `ConfirmationCardTest`, `MacroRecordingTest`, `HistoryViewModelSaveMacroTest`.
- **NOT verified:** nothing was run on a phone; no local compiler was available, so CI is the first compile. `AgentLoop` is not run by any test; its order is pinned by source tripwires.

## Release signing job and install checklist (build/release-sign, 2026-12-12)

- **New CI jobs** (appended to `.github/workflows/android-ci.yml`, nothing else in the workflow changed): `sign-release-check (throwaway key)` on pull requests and `sign-release (R8 release APK, fixed key)` on pushes to `main`. Both take the `app-release-unsigned` artifact the `release-build` job already uploads (the APK built with `-PallowUnsignedRelease`). `sign-release` uses the same protected environment (`debug-signing`), the same three secrets, the same key and the same `apksigner` commands as `sign`, never checks out the repository, never runs Gradle, and uploads `opendroid-release-signed` for 7 days. The existing `sign` job is unchanged. No new secrets.
- **One addition beyond "same commands":** both new jobs first run `zipalign -c -v 4` on the APK. It only checks and signs nothing. It is there because `apksigner` would happily sign a badly aligned APK that Android 11+ then refuses to install.
- **Guesses:** that the unsigned release APK from AGP is already zipaligned (if not, the `zipalign -c` line fails the rehearsal on the PR, which is the point of the rehearsal); that the file name pattern `unsigned/*.apk` finds exactly one APK (the debug job uses the same pattern); that `sign-release` needs its own approval click, because it is a separate job in the same environment. Each push to `main` now asks for up to two approvals.
- **NOT verified:** the real `sign-release` run (it only runs on `main` after you approve; the PR only rehearses it with a throwaway key); that the signed release APK installs; that it runs. **The R8 release APK has never run on a phone.** R8 may remove code that is reached only by reflection, and no CI check can see that. Fallback: the debug-signed APK.
- **Open gap:** the signing certificate fingerprint is not recorded anywhere in the repository. `docs/INSTALL-CHECKLIST.md` tells the owner to record it from the first approved signing run.
- `docs/INSTALL-CHECKLIST.md` rewritten: which APK is which, the full phone test list in order (permissions, fingerprint gate, blind outside the allowed app, confirm card refusing over 500 characters, agent folder), a safe first task (Firefox test-only, public page, nothing logged in), certificate check, and removal. The checklist steps are written from the code and docs, not from a phone run.
