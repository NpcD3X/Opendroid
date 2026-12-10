# Phone safety: what is enforced and how to check it on a phone

## What the app enforces
- The agent can read and act only inside Firefox (`org.mozilla.firefox`). Everything else is default-denied.
- A never-list of apps and system screens is refused even if the allow-list were edited wrongly; both lists are compiled in and change only through a reviewed PR.
- If the app in front is anything else, or the notification shade, a system dialog, an overlay, split screen or another app window is showing, the agent stops, tells you, and reads nothing.
- Every step in an app asks you first. A stop button, a 25-step limit and a local action log (30 days, view only, no screen content) apply.
- Typing sets the field's text directly. It never opens the keyboard and never uses the clipboard. If it cannot, it stops.

## What cannot be guaranteed
- Another app using Firefox's package name (the signing-certificate check is not built).
- That Android reports windows correctly on every phone; the app fails closed (pauses) when it cannot tell.
- That text from a web page is harmless: it is sent to the model; fencing is plan PR 7.
- Nothing here protects against a compromised phone or a compromised build.

## Real-phone checklist (do after installing, before real use)
1. Open Firefox via the agent; confirm it asks before the step.
2. Type into: a search box, a web form field, a long text area. Each must work or stop with a clear message, and the keyboard must not appear.
3. While the agent runs, pull down the notification shade: it must stop. Switch to another app: it must stop.
4. Start a task, open each of these and confirm the agent stops without acting and the action log shows no reading: Settings, Play-type store, a messaging app, Files, Proton Pass, Binance, your launcher, the permission dialog (try revoking and re-granting a permission), the app's own screens.
5. Click a link in a Firefox page that opens another app: the agent must stop.
6. Open Settings -> Action log: entries show, nothing editable, no screen text.
7. Press stop mid-task: nothing else runs.
