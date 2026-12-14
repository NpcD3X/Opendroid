# Security inventory — factual, no opinions

Read from `origin/main` at commit **5a16a7e28fcffed869f14478edea4ba702f5b695** (2026-12-12).
Line numbers are from that commit. “No use found” means a search of `app/src/main` found no caller.

## Manifest permissions

Manifest: `app/src/main/AndroidManifest.xml`.

| Permission (manifest line) | Code that uses it |
|---|---|
| `android.permission.INTERNET` (6) | No explicit API call; network access is OkHttp in `app/src/main/java/com/opendroid/ai/core/llm/providers/OpenRouterProvider.kt:59` through the lock in `app/src/main/java/com/opendroid/ai/core/network/NetworkLock.kt:22-31`. |
| `android.permission.ACCESS_NETWORK_STATE` (7) | `app/src/main/java/com/opendroid/ai/core/agent/DeviceStateProvider.kt:54,91,232,249` (ConnectivityManager, network callback). |
| `android.permission.FOREGROUND_SERVICE` (8) | `app/src/main/java/com/opendroid/ai/core/service/OpenDroidService.kt:28` (`startForegroundService`), `:51-53` (`startForeground`). |
| `android.permission.FOREGROUND_SERVICE_SPECIAL_USE` (9) | Same service; manifest declares the service type at `AndroidManifest.xml:46`; `app/src/main/java/com/opendroid/ai/core/service/OpenDroidService.kt:48-53` picks the type. |
| `android.permission.USE_BIOMETRIC` (10) | `app/src/main/java/com/opendroid/ai/core/security/AndroidBiometricGate.kt:159-176` (platform `BiometricPrompt`). |
| `android.permission.POST_NOTIFICATIONS` (11) | `app/src/main/java/com/opendroid/ai/core/service/OpenDroidService.kt:66-85` (notification channel/notification); requested in `app/src/main/java/com/opendroid/ai/core/permissions/PermissionModel.kt:60-64` on API 33+. |
| `android.permission.BIND_ACCESSIBILITY_SERVICE` (12) | Manifest service declaration at `AndroidManifest.xml:54-64`; the service class is `app/src/main/java/com/opendroid/ai/accessibility/OpenDroidAccessibilityService.kt:14`. |

## Network hosts and URLs

| Target | Where |
|---|---|
| `openrouter.ai` (only allowed host) | `app/src/main/java/com/opendroid/ai/core/network/NetworkLock.kt:14`; enforced in the interceptor at `:22-31` and for redirects at `:28-31`. |
| `https://openrouter.ai/api/v1/chat/completions` | `app/src/main/java/com/opendroid/ai/core/llm/providers/OpenRouterProvider.kt:59`. |
| No cleartext | `app/src/main/res/xml/network_security_config.xml:3` (`cleartextTrafficPermitted="false"`). |
| Other URL string in main code | None found; a quoted-`https://` search of `app/src/main` returns only the OpenRouter endpoint. |

The fixed provider slugs (`inceptron/fp4`, `baseten/fp8`) in `app/src/main/java/com/opendroid/ai/core/llm/OpenRouterPolicy.kt:17-20` are request parameters to OpenRouter, not hosts the app contacts.

## Dependencies (`app/build.gradle`)

| Dependency (line) | Where used |
|---|---|
| `androidx.core:core-ktx:1.18.0` (201) | `app/src/main/java/com/opendroid/ai/MainActivity.kt:13`; `app/src/main/java/com/opendroid/ai/core/service/OpenDroidService.kt:10`. |
| `androidx.documentfile:documentfile:1.0.1` (202) | `app/src/main/java/com/opendroid/ai/core/storage/StorageWorkspaceProvider.kt:12`. |
| `androidx.lifecycle:lifecycle-runtime-ktx:2.8.7` (203) | `app/src/main/java/com/opendroid/ai/ui/screens/PermissionsScreen.kt:67-68` (other lifecycle imports across UI). |
| `androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7` (204) | No direct import found (no `androidx.lifecycle.viewmodel.compose` import). |
| `androidx.activity:activity-compose:1.13.0` (205) | `app/src/main/java/com/opendroid/ai/MainActivity.kt:6-7` (`ComponentActivity`, `setContent`). |
| `androidx.compose:compose-bom:2026.06.01` (208) | Version alignment only; source imports below. |
| `androidx.compose.ui:ui` (209) | `app/src/main/java/com/opendroid/ai/MainActivity.kt:8`. |
| `androidx.compose.ui:ui-graphics` (210) | `app/src/main/java/com/opendroid/ai/ui/theme/Color.kt:8` (representative). |
| `androidx.compose.ui:ui-tooling-preview` (211) | No direct import found; preview tooling. |
| `androidx.compose.material3:material3` (212) | `app/src/main/java/com/opendroid/ai/MainActivity.kt:9`; `ui/screens/SettingsScreen.kt:23-27`. |
| `androidx.compose.material:material-icons-extended` (213) | `app/src/main/java/com/opendroid/ai/ui/Navigation.kt:9-10`; `ui/screens/SettingsScreen.kt:19-22`. |
| `androidx.navigation:navigation-compose:2.9.8` (214) | `app/src/main/java/com/opendroid/ai/ui/Navigation.kt:30-32`. |
| `androidx.room:room-runtime:2.8.4` (217) | `app/src/main/java/com/opendroid/ai/di/DatabaseModule.kt:34-51`; `data/db/OpenDroidDatabase.kt:49-76`. |
| `androidx.room:room-ktx:2.8.4` (218) | No direct import found; DAO suspend support. |
| `androidx.room:room-compiler:2.8.4` (ksp, 222) | Build-time annotation processor only; no source import. |
| `androidx.work:work-runtime-ktx:2.11.2` (225) | No use found in `app/src/main` (no `androidx.work` import). |
| `androidx.datastore:datastore-preferences:1.1.1` (228) | `app/src/main/java/com/opendroid/ai/data/repository/SettingsRepository.kt:11,35`. |
| `com.google.dagger:hilt-android:2.60.1` (231) | `app/src/main/java/com/opendroid/ai/MainActivity.kt:20`; `ui/viewmodel/SettingsViewModel.kt:20`. |
| `com.google.dagger:hilt-compiler:2.60.1` (ksp, 232) | Build-time annotation processor only. |
| `androidx.hilt:hilt-navigation-compose:1.1.0` (233) | `app/src/main/java/com/opendroid/ai/ui/Navigation.kt:23`. |
| `com.squareup.okhttp3:okhttp-bom:5.4.0` (239) | Version alignment only. |
| `com.squareup.okhttp3:okhttp` (240) | `app/src/main/java/com/opendroid/ai/core/llm/providers/OpenRouterProvider.kt:13-16`; `core/network/NetworkLock.kt:3-5`. |
| `com.squareup.okhttp3:logging-interceptor` (241) | No direct import found. |
| `com.google.code.gson:gson:2.11.0` (243) | `app/src/main/java/com/opendroid/ai/core/llm/providers/OpenRouterProvider.kt:3`. |
| `com.google.guava:guava:33.4.8-jre` (247) | No direct import found; build comment says it supplies `ListenableFuture` for AndroidX at run time (`app/build.gradle:245-247`). |
| `org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1` (250) | `app/src/main/java/com/opendroid/ai/data/models/Plan.kt:3`; `AgentLoop.kt:45-50`. |
| `junit:junit:4.13.2` (253) | Tests, e.g. `app/src/test/java/com/opendroid/ai/di/AppModuleTest.kt:3-4`. |
| `androidx.room:room-testing:2.8.4` (254) | `app/src/test/java/com/opendroid/ai/data/db/OpenDroidDatabaseMigrationTest.kt` (Room migration tests). |
| `androidx.test:core:1.6.1` (255) | `app/src/test/java/com/opendroid/ai/core/security/BackupPostureTest.kt:5`. |
| `androidx.navigation:navigation-testing:2.9.8` (257) | `app/src/test/java/com/opendroid/ai/ui/OpenDroidNavigationBackStackTest.kt:5-6`. |
| `org.robolectric:robolectric:4.16.1` (260) | `app/src/test/java/com/opendroid/ai/core/security/GateActivityProviderTest.kt:8-9`. |
| `androidx.compose:compose-bom` (test, 262) | Test version alignment. |
| `androidx.compose.ui:ui-test-junit4` (test, 263) | Compose UI tests under `app/src/test`. |
| `com.squareup.okhttp3:okhttp-bom` (test, 266) | Test version alignment. |
| `com.squareup.okhttp3:mockwebserver3` (267) | `app/src/test/java/com/opendroid/ai/core/net/TestHttp.kt` and network tests. |
| `com.squareup.okhttp3:okhttp-tls` (268) | Network-stack tests (search `okhttp3.tls` in `app/src/test`). |
| `androidx.test.ext:junit:1.1.5` (269) | Instrumentation tests under `app/src/androidTest`. |
| `androidx.test.espresso:espresso-core:3.5.1` (270) | Instrumentation tests under `app/src/androidTest`. |
| `androidx.test:core:1.6.1` (androidTest, 273) | `app/src/androidTest/java/com/opendroid/ai/accessibility/ClickTargetingAccuracyInstrumentationTest.kt`. |
| `androidx.compose:compose-bom` (androidTest, 274) | Test version alignment. |
| `androidx.compose.ui:ui-test-junit4` (androidTest, 275) | Compose instrumentation tests. |
| `androidx.compose.ui:ui-tooling` (debug, 276) | Debug tooling; no source import. |
| `androidx.compose.ui:ui-test-manifest` (debug, 277) | Debug/test host activity; no source import. |

## Storage on disk and in the database

### SharedPreferences

| File | Contents | Encrypted? | Where |
|---|---|---|---|
| `opendroid_provider_credentials` | One record per provider API key/token; tombstones; versioned AES-GCM envelopes. | Yes, AES-256-GCM via Android Keystore. | `core/security/ProviderCredentialStore.kt:176-177`, envelopes at `KeystoreSecretStorage.kt:103-121`. |
| `opendroid_user_profile` | Profile name and date of birth envelopes. | Yes, AES-256-GCM, separate alias. | `core/security/UserProfileStore.kt:73-75`. |
| `opendroid_sensitive_memory` | Level-4 sensitive memory values as envelopes keyed per entry (AAD includes the key). | Yes, AES-256-GCM. | `core/security/SensitiveMemoryStore.kt:26-29,86`; crypto at `KeystoreSecretStorage.kt:103-121`. |
| `opendroid_biometric_gate` | Base64 IV and ciphertext of a random 32-byte token; no plaintext token. | Yes, AES-GCM with a per-use auth-bound Keystore key. | `core/security/AndroidBiometricGate.kt:238-245,289-292`. |
| `opendroid_app_settings` | Onboarding-completed boolean; Hugging Face last-verified display string. | No (plaintext app-private). | `core/settings/AppSettingsStore.kt:78-86,103`. |
| `permission_asked` | Set of permission names already asked. | No. | `core/permissions/PermissionAskedStore.kt:7-26`. |
| `opendroid_storage_prefs` | Custom SAF folder URI string. | No. | `core/storage/StorageWorkspaceProvider.kt:36,56-72`. |
| `opendroid_memory_maintenance` | Legacy-memory cleanup marker/version. | No. | `core/memory/LegacyPoisonedMemoryCleanup.kt:33,54`. |
| `opendroid_prefs` | Legacy preference file read for migration (profile/credentials/onboarding). Removed keys are deleted by the migration. | Mixed legacy history; current writes go to the dedicated files above. | `core/security/KeystoreSecretStorage.kt:335,376`; `LegacyPreferenceMigration.kt`; `LegacySecurePreferenceInventory.kt:33-38`. |

### DataStore

| File | Contents | Encrypted? | Where |
|---|---|---|---|
| `settings` (DataStore file) | `llm_config` JSON: fixed provider/model selections, dark mode, onboarding-related flags, non-secret settings. Provider keys are stripped before writing and live in the credential store. | No (plaintext DataStore). | `data/repository/SettingsRepository.kt:35,57,274-307`; migration/strip at `:130-...`. |

### Room database

Database file: `opendroid_database` (Room version **11**, `exportSchema = true`), built at `di/DatabaseModule.kt:34-51`, declared at `data/db/OpenDroidDatabase.kt:49-74`.

| Table | Contents | Where |
|---|---|---|
| `chat_sessions` | Chat session metadata. | `data/db/entities/ChatSessionEntity.kt:15`. |
| `conversations` | Message text, sender, timestamp, badge, session id. | `ConversationEntity.kt:7-20`. |
| `plans` | Goal, step JSON (redacted on write), status, timestamps. | `PlanEntity.kt:6-15`. |
| `memories` | Memory key/value, type, TTL, category. | `MemoryEntity.kt:6-14`. |
| `task_history` | Step id/plan id, description, action, params JSON (redacted), result/error (sanitized), timestamp. | `TaskHistoryEntity.kt:6-18`. |
| `macros` | Macro records. | `MacroEntity.kt:6`. |
| `unknown_actions` | Unknown model action names and fix status. | `UnknownActionEntity.kt:6`. |
| `notifications` | Notification entities. | `NotificationEntity.kt:6`. |
| `models` | Model catalog rows. | `ModelEntity.kt:16`. |
| `crash_logs` | Exception class/message/thread/stack trace plus device metadata; redactor applied before writing. | `CrashLogEntity.kt:9-20`. |
| `habit_events`, `habit_routines` | Legacy habit data. | `HabitEventEntity.kt:8`; `HabitRoutineEntity.kt:8`. |
| `social_accounts`, `social_posts`, `social_comments`, `social_interactions`, `social_analytics_snapshots`, `social_campaigns`, `social_automation_rules`, `social_audit_logs` | Legacy social tables still in the schema. | `SocialEntities.kt:8,30,69,99,127,158,183,205`. |

The database is **not encrypted** by the app. Room/SQLite files, WAL and journal files are plaintext in app-private storage.

### Files

| Path | Contents | Encrypted? | Where |
|---|---|---|---|
| `filesDir/action_log/YYYY-MM-DD.log` | Tab-separated time, action, package, outcome, detail (character/byte counts); never screen/file text. Deleted after 30 days. | No. | `core/guard/ActionLogStore.kt:29,48,67-73,82-84`. |
| `filesDir/request_audit.jsonl` | Time, model, provider, region, request bytes, outcome; never content or keys. | No (comment says PR 9). | `core/llm/RequestAuditLog.kt:10-27`. |
| `filesDir/agent_folder/` | Flat `.txt`/`.md` files created by the agent, plus transient hidden temp files for atomic create. | No. | `core/storage/AgentFolder.kt:17-32,108-116,212`. |
| External `workspace/` under `getExternalFilesDir` | Legacy storage workspace used by `StorageWorkspaceProvider`; no caller of that object was found in `app/src/main`. | No. | `core/storage/StorageWorkspaceProvider.kt:121-122`. |
| App-private DataStore/Room files | See above. | No. | as above. |

Backups are disabled: `AndroidManifest.xml:21` (`allowBackup="false"`), with data extraction/backup rules at `:23-24`.

## Secret / API key read and write sites

| Operation | Where |
|---|---|
| Save OpenRouter key from UI (debounced, fingerprint-gated) | `ui/viewmodel/SettingsViewModel.kt:145-170` (`updateApiKey`), gate at `:154`. |
| Persist credentials | `data/repository/SettingsRepository.kt:274-307` → `ProviderCredentialStore.kt:227-236` (`write`/`remove`). |
| Encrypt/decrypt credential envelopes | `core/security/KeystoreSecretStorage.kt:103-121`; key created without user-auth requirement at `:97-99`. |
| Read credentials for a request | `data/repository/SettingsRepository.kt:88-95`; `core/llm/LLMProviderFactory.kt:153-158`; `core/llm/providers/OpenRouterProvider.kt:36-37`. |
| Send key to OpenRouter | `core/llm/providers/OpenRouterProvider.kt:60` (`Authorization: Bearer`). |
| Register the key for log redaction | `core/llm/providers/OpenRouterProvider.kt:70` (`knownSecrets`). |
| Clear/reset credentials (fingerprint-gated) | `ui/viewmodel/SettingsViewModel.kt:134-143`; `ProviderCredentialStore.kt:242-274`. |
| User profile name/DOB write | `core/security/UserProfileStore.kt:64-68`; envelopes at `:52-61`. |
| Level-4 sensitive memory write/read/remove | `core/security/SensitiveMemoryStore.kt:34-56`. |
| Biometric gate token store/read | `core/security/AndroidBiometricGate.kt:238-245`. |
| Legacy key migration | `core/security/LegacyPreferenceMigration.kt`; inventory at `LegacySecurePreferenceInventory.kt:33-38`; called from `SettingsRepository.kt:68-81`. |

## Exported Android components

| Component | Exported | Where |
|---|---|---|
| `com.opendroid.ai.MainActivity` | `true`; launcher `MAIN`/`LAUNCHER` intent filter. | `AndroidManifest.xml:32-41`. |
| `com.opendroid.ai.accessibility.OpenDroidAccessibilityService` | `true`, protected by `BIND_ACCESSIBILITY_SERVICE`; accessibility-service intent filter. | `AndroidManifest.xml:54-64`. |
| `com.opendroid.ai.core.service.OpenDroidService` | `false`. | `AndroidManifest.xml:44-51`. |
| Any other component | None declared. | `AndroidManifest.xml:19-66`. |

## Changes in build/phone-test-fixes

- No new permission, exported component or host. New action: `SEARCH` (types into Firefox's own search field through the accessibility service; no intent or URL).
- Approval: one fingerprint on the plan, bound to a hash of the steps (`core/agent/PlanApproval.kt`). No typed approval.
- Screen guard: `core/guard/ScreenWait.kt` pauses up to 60 s when Firefox is not the only window in front; lock or screen off stops.
- Macros: the Logs-screen button and saving path are removed. Nothing replays a macro. The `macros` table, DAO and Memory-screen list remain.
- Limits: 30 steps and 12 SEARCH steps per task; page text 1,500 tokens per page and 8,000 per task.

## Accessibility service: what it can see and do

Config: `app/src/main/res/xml/accessibility_service_config.xml`.

- Event types: `typeAllMask` (line 3).
- Feedback type: `feedbackGeneric` (4).
- Flags: `flagDefault|flagRetrieveInteractiveWindows|flagIncludeNotImportantViews|flagReportViewIds` (5).
- Package filter: `org.mozilla.firefox` only (6).
- `canRetrieveWindowContent="true"` (7); `canPerformGestures="true"` (8).

Service code (`app/src/main/java/com/opendroid/ai/accessibility/OpenDroidAccessibilityService.kt`):

- `currentGate()` reads only window type/flags and, for `TYPE_APPLICATION` windows only, the window root's package name; it recycles each root (`:27-46`).
- `guardedRoot()` is the only route to the active window; it requires `ScreenGate` Allowed and an allow-listed package (`:53-62`).
- `onAccessibilityEvent` records nothing (`:69-71`).
- `findAndClick(text)` and `findAndClickById(viewId)` perform `ACTION_CLICK` on matching nodes or a clickable ancestor (`:84-111`).
- `findAndType*` perform `ACTION_SET_TEXT` on an editable node (`:113-136`); `AccessibilityNodeTraversal.kt:151`.
- `performImeEnter` uses `ACTION_IME_ENTER` on API 30+, else clicks a control labelled search/go/send/done/submit/ok/enter (`:138-169`).
- `performScroll` performs `ACTION_SCROLL_FORWARD/BACKWARD` (`:171-181`).
- `getScreenText` returns text from `AccessibilityNodeTraversal.screenText` on the guarded root (`:196-201`).
- Screenshots are disabled: `takeScreenshotAndEncode()` always returns `null` (`:203-209`).
- `GenericAppAutomator` also exposes `pressBack()` and `pressHome()` (`GenericAppAutomator.kt:66-74`); no core action or schema entry calls them (core actions are listed in `core/guard/CoreActions.kt:9-20`).
- No `dispatchGesture`, `takeScreenshot`, `MediaProjection`, clipboard or keyboard calls exist in the service; guarded by `core/guard/PhoneSafetySourceGuardTest.kt`.

## What I could not determine

- Whether the Android Keystore keys are hardware-backed/StrongBox on any particular phone; the code only uses the platform Keystore (`KeystoreSecretStorage.kt:144-150`).
- Whether legacy `opendroid_prefs` data is fully erased on an already-upgraded install; the migration code deletes known keys, but no phone/upgrade run is in this repo.
- Whether DataStore/Room write-ahead logs and SQLite journals exist outside the documented paths at rest, or whether the OS encrypts app-private storage on a given phone (file-based encryption is device-specific).
- Whether the OpenRouter endpoint redirects or contacts any other host; `NetworkLock` blocks non-allowed hosts and redirects, but no live request was made here.
- Whether `androidx.work` is used at runtime by any transitively loaded code; no direct source use was found.
- Whether the accessibility service receives the expected event/window data from Firefox on a real phone; `docs/PHONE-SAFETY.md` and `docs/AUDIT-NOTES.md` say this needs a phone.
- What, if anything, `StorageWorkspaceProvider` is used by outside this repository's searched sources (no main-source caller was found).
- The exact contents of legacy files after a real migration; tests use fakes.
