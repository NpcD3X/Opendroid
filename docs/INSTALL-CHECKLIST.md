# Install checklist

First install of a build (package `com.npcd3x.opendroid`). CI compiles and tests; nothing
here has been done on a real phone by the agent.

## Before installing

1. Confirm the APK is the one CI produced for the commit under review. An unsigned release
   APK is not installable; use the fixed-key debug APK or a release signed by the owner.
2. On a phone that already has an older OpenDroid (`com.opendroid.aiagent` or
   `com.opendroid.ai`), note that the new package installs **alongside** it; uninstall the old
   one first if only one should remain, after exporting anything you need.
3. Android 11 (API 30) or newer is needed. Older phones install the app, but every
   fingerprint-gated action (starting a task, opening Settings, changing the key) is refused,
   because the strength of the fingerprint cannot be checked there.

## Install and first run

1. Install the APK. The launcher label is still OpenDroid.
2. Complete onboarding. Enter the name the assistant should use; nothing else is required.
3. Open the Permissions screen. On current builds the only runtime app permission is
   notifications; the Accessibility Service is enabled manually in Android Settings. The
   screen still shows legacy cards for removed permissions (SMS, camera, storage, etc.);
   they grant nothing and are a follow-up cleanup, not a capability.
4. Android Settings → Accessibility → OpenDroid → ON. Confirm the service shows as enabled.
5. Open Settings: a fingerprint prompt appears. On the first use it creates the Keystore key
   and token; the Settings tab opens.
6. Enter the OpenRouter key; the prompt appears after typing pauses. Confirm.
7. Press “Test connection”; confirm with a fingerprint. A failure here is a key/network
   problem, not a gate problem.
8. Enable notifications if you want the foreground-service notice visible.

## First task and safety checks

1. Open Firefox through the agent, approve the plan (fingerprint) and each step (confirmation).
2. While the agent is running, pull down the notification shade; the agent must stop and read
   nothing.
3. Switch to any other app (Settings, Files, Proton Pass, launcher); the agent must stop.
4. Ask the agent to save `notes.txt` and read it back. The approval card names the file only;
   the summary carries the `File text` badge.
5. Open Settings again: it must prompt again (no cached approval).
6. Settings → Action log: entries show action, package, outcome, and file name/size only; no
   screen or file text.
7. Lock the phone, unlock with PIN/pattern only, then try a gated action: it must be denied,
   with no PIN/pattern fallback.

## After install

- Add a fingerprint in system settings, then try a gated action: it must be denied with
  “Your fingerprints changed…”. Clear the app's data to set it up again (nothing is recreated
  silently).
- To remove everything: clear app data, then uninstall. The app-private agent folder and its
  files are removed with it.
- Record any phone-specific failures in `docs/AUDIT-NOTES.md` (another reviewer owns that file;
  send them the notes rather than editing it in this PR).
