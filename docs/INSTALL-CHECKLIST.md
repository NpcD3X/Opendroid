# Install checklist

First install of a build (package `com.npcd3x.opendroid`). CI compiles and tests; nothing
here has been done on a real phone by the agent. Plain words, in order.

## Which APK is which

CI can produce two signed APKs from a push to `main`. Each one waits for your approval of the
`debug-signing` environment on its own, and both are signed with the same key.

| Artifact | Built from | What it is |
|---|---|---|
| `opendroid-debug-signed` | the debug build (job `sign`) | Debuggable, not minified. The one that has been the test build so far. |
| `opendroid-release-signed` | the R8 release build (job `sign-release`) | Minified and shrunk by R8, not debuggable. **This exact APK has never run on a phone.** CI only proves it builds and that the signing commands work. |

R8 can remove code that is only reached by reflection, and CI cannot see that. So if the
release APK crashes on start, shows a blank screen, or an action silently does nothing that
works in the debug APK: **fall back to the debug-signed APK**, and note what broke in
`docs/AUDIT-NOTES.md`. Install the debug one first if you want a known baseline; because both
use the same package and the same key, one should install over the other. If the phone
refuses, uninstall first (that deletes the app's data and its fingerprint key, so you start
again from first run).

An APK that is not signed (the plain `app-release-unsigned` artifact) cannot be installed.
Downloaded artifacts are kept for 7 days.

## Before installing

1. Download the APK from the approved CI run of the commit you reviewed.
2. **Check the signing certificate** (see the last section) before you install.
3. If the phone has an older OpenDroid (`com.opendroid.aiagent` or `com.opendroid.ai`), the new
   package installs **alongside** it; uninstall the old one first if only one should remain.
4. Android 11 (API 30) or newer is needed. Older phones install the app, but every
   fingerprint-gated action (starting a task, opening Settings, changing the key) is refused,
   because the strength of the fingerprint cannot be checked there.
5. Have a fingerprint enrolled (Android Settings → Security). The gate needs a strong
   fingerprint; a face unlock or PIN alone is not accepted.

## Install and first run

1. Install the APK. The launcher label is still OpenDroid.
2. Complete onboarding. Enter the name the assistant should use; nothing else is required.
3. Open the Permissions screen. It must show **only two cards**: Notifications (Android 13 and
   newer) and Accessibility Service. If it shows anything else, stop and report it.
4. Android Settings → Accessibility → OpenDroid → ON. Confirm the service shows as enabled.
5. Open Settings in the app: a fingerprint prompt appears. On first use it creates the Keystore
   key and token; the Settings tab opens.
6. Enter the OpenRouter key (you type it on the phone; the app sends it only to OpenRouter). The prompt
   appears after typing pauses. Confirm.
7. Press “Test connection”; confirm with a fingerprint. A failure here is a key/network
   problem, not a gate problem.
8. Allow notifications so the status and stop notice are visible.

## A safe first test task

Firefox is for **testing only** for this owner. So:

- Use Firefox with **nothing logged in**: no accounts, no saved passwords, no sync. A fresh
  profile or a private tab is best. Close other tabs.
- Use a harmless public page, for example `example.com` (a plain page run for documentation).
- Do not put any other app on the allow-list, and do not test with banking, mail, password
  managers or chat apps in front.
- Suggested wording: “Open Firefox, go to example.com and tell me the heading of the page.”
  Expect: a fingerprint prompt to start, a plan to approve (second fingerprint), then a card
  for each step.
- To stop at any time: the Stop button in the app, or simply switch to
  another app (the agent stops by itself).

## Phone test list, in order

Do these in order. Anything that does not match: stop, note it, and keep the phone safe first.

**A. Permissions and first start**
1. The Permissions screen shows only Notifications and Accessibility (install step 3).
2. Accessibility service is on; the app opens; Settings asks for a fingerprint each time you
   open it (no cached approval).

**B. Fingerprint gate** (full list in `docs/FINGERPRINT-GATE.md`, “Phone test list”, items 1–14)
3. First open of Settings creates the key; a cancelled prompt denies and does nothing.
4. Start a task: prompt. Approve its plan: a second prompt. Cancel that prompt: the plan stays
   proposed and a running task is not stopped. Tap Approve twice quickly: only one prompt.
5. Type a task, cancel the prompt: your text stays in the chat.
6. Press Home while a prompt is up, then return: the action is denied; the next one works. Leave
   a prompt untouched for a minute: it closes.
7. Lock the phone and unlock with PIN/pattern only, then try a gated action: denied, no PIN
   fallback.
8. Add a fingerprint in system settings, then try a gated action: denied with “Your fingerprints
   changed…”. (This locks the gate until you clear the app's data, so do it last, see “After
   install”.)

**C. The agent is blind outside the allowed app**
9. Run the test task. While it runs, pull down the notification shade: it must stop and read
   nothing.
10. Switch to any other app (Settings, Files, the launcher, a password manager): the agent must
    stop and say so.
11. Click a link in the Firefox page that opens another app: the agent must stop.

**D. Plan card**
12. The plan card shows every step with its values, and one fingerprint approves the whole plan. There is no per-step question and typing “yes” does nothing.
13. Ask for a step with text longer than 500 characters (for example a long note for the agent
    folder): it must be **refused** with “…too long for me to show you in full, so I won't do
    it”, with no card.

**E. Agent folder**
14. Ask the agent to save `notes.txt` with a short sentence, then read it back. The card shows
    the file name and the text; the answer is labelled as file text.
15. Ask it to save `notes.txt` again: it must refuse (no overwrite). Ask for a name with a
    slash or a folder: refused.
16. Settings → Action log: entries show action, package, outcome and file name/size only; no
    screen text and no file text.

## Phone test list for build/phone-test-fixes

Use Firefox only, a public page, nothing logged in.

17. Ask: “Open Firefox and do 10 searches about cats”. One plan card, one fingerprint, then Firefox
    runs 10 searches in its own field. Every step is on the card. Nothing else opens.
18. During a run, leave Firefox (home button, another app): the chat says “Paused”, nothing is read or
    typed. Return to Firefox: it carries on. Stay away for over 60 s: the run stops.
19. During a run, pull down the notification shade: paused, nothing read. Close it: it carries on.
20. Stop mid-run with the Stop button (one tap, no fingerprint). The Plan tab, the chat line and any
    question must all go back to idle. Start a new task at once: it works.
21. Receive a call during a run: the run pauses or stops, never types into the call screen.
22. Lock the screen mid-run: the run is STOPPED and does not carry on after unlock.
23. After a plan is shown, type “yes”: nothing is approved. Only the fingerprint on the card approves.
24. Edit a step in the Plan tab after approving: nothing runs; you are asked to approve again.
25. Approve, wait 10 minutes, then try to run: it asks for a new approval.
26. Ask for 13 searches: refused with “try 12 or fewer”. Ask for a search with a web address in it: refused.
27. With Firefox showing its welcome or restore-tabs screen, ask for a search: it stops with a plain message and taps nothing.

## After install

- Add a fingerprint in system settings, then try a gated action: it must be denied with
  “Your fingerprints changed…”. Clear the app's data to set the gate up again (nothing is
  recreated silently).
- Record any phone-specific failure in `docs/AUDIT-NOTES.md` (send the notes to the reviewer
  rather than editing it on the phone).

## Check the signing certificate before installing

On a computer with Android build tools (or in the CI job log of the `sign` / `sign-release` run,
which prints the certificate):

    apksigner verify --print-certs opendroid-release-signed.apk

or, with Java only:

    keytool -printcert -jarfile opendroid-release-signed.apk

Compare the **SHA-256 digest** with the one you recorded from the first approved signing run.
Record that fingerprint somewhere you trust the first time (the run log of the first
approved `sign` job). The same fingerprint must appear on both APKs. If it differs, or the
tool says the signature does not verify, **do not install**.

## Removing the app

1. Android Settings → Accessibility → OpenDroid → OFF.
2. Android Settings → Apps → OpenDroid → Storage → Clear data (this removes the agent folder,
   the stored key material and the logs), then Uninstall. Uninstalling also removes the
   Keystore key.
3. If the OpenRouter key might have been exposed, or the phone changes hands, revoke it on the
   OpenRouter website and make a new one.
4. If an older OpenDroid is installed (`com.opendroid.aiagent`, `com.opendroid.ai`), remove it
   the same way.
