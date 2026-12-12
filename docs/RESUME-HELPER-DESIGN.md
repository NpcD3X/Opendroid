# Resume helper — design (proposal, not implemented)

Status: **proposal**. No code, dependency or manifest change is part of this note.

A fixed-code helper (not the AI agent, not a model-driven action) whose only job is to tap the
send control **once** in **one named chat**, after the user has composed a message.

## Current constraints this design must respect

- The agent can read or act only in Firefox (`core/guard/AppPolicy.ALLOW_LIST` is
  `org.mozilla.firefox` only; `AppPolicy.kt:18-19`) and only through the guarded accessibility
  path (`OpenDroidAccessibilityService.guardedRoot()`, `:53-62`).
- Every app action is confirmed; the fingerprint gate is required for task start, plan approval,
  settings and key changes. `GATED_ACTIONS` exists and is enforced in `AgentLoop` but is empty
  today.
- The action log is metadata-only and the plan/task history already scrubs page and file text.

Therefore the helper can only work in **a web chat open in Firefox** (for example a web client).
If the named chat is a native messaging app, the current allow-list refuses it; enabling it
would require a separate, reviewed allow-list change and is out of scope for this design.

## Threat model

Assets: message content, the wrong-chat recipient, the one-tap capability, and the fingerprint
gate.

Threats considered:
- A hostile page or overlay changes the visible UI or accessibility nodes so the helper taps
  “send” somewhere else, or a different chat with a similar title.
- The wrong chat is open (same title, duplicate title, stale tab, or a newly focused chat).
- The helper is reused or replayed to send more than once, or silently retried after an
  uncertain tap.
- The helper is asked to type or replace the message, attach something, or choose a recipient.
- The fingerprint gate is bypassed by a cached approval, a boolean flag, a background start or
  a device-credential/PIN fallback.
- The app is not in the foreground, or another window (keyboard, dialog, shade, overlay, split
  screen) is beside/over Firefox.
- Message text or chat contents leak into the action log, plan/history, crash log, memory or a
  network request.
- The helper is exposed as an arbitrary model action, so a hostile page can order it.

Out of scope: a compromised phone, a compromised build, a fake Firefox package with the same
name, and a native messaging app (not on the current allow-list).

## Shape

- Compiled Kotlin object/class with no model input: no prompt, no AI plan, no dynamic action
  selection. It receives only the configured chat title and a single invocation.
- It may call only the existing guarded primitives needed to find the chat and that chat's send
  control; it must not compose text, choose a recipient, attach files, or send anything else.
- It must be registered as a gated action/entry point, not reachable as an arbitrary model
  action. If added to `GATED_ACTIONS`, `AgentLoop`'s existing refusal path applies.

## Gate and confirmation

- **Fresh fingerprint immediately before the one tap**, through the existing `BiometricGate`;
  no cached approval, no second use without a new prompt.
- **Separate user confirmation** for this helper's invocation, like every other step.
- The helper is **disabled if the fingerprint gate is unavailable** (API below the gate floor,
  no biometric, lockout, invalidated key) and on any ScreenGate pause (other app, dialog,
  shade, overlay, split screen).
- No PIN/pattern/password fallback. A denial means the tap does not happen and the helper
  reports a plain message.

## What it can never do

- Choose or change the chat/recipient; the chat title is fixed and must match exactly once.
- Type, paste, edit or clear the message; it only taps send.
- Send more than one message per invocation; it must abort if more than one matching send
  control is visible or if the chat title is ambiguous/missing.
- Read, retain, log or transmit the message content or the chat contents.
- Retry silently, queue, schedule, run in the background, or act outside a foreground Firefox
  window.
- Work in any other app, including native messaging apps, Settings, Files, the keyboard or the
  notification shade.
- Bypass the per-step confirmation, the step limit, the stop switch, the action log, the
  fingerprint gate or `AppPolicy`.
- Open links, attachments, payments or any other control; only the send control is tapped.

## Failure handling

- Ambiguous title, missing chat, zero or multiple send controls, stale UI, overlay/other app in
  front, cancellation, lockout or any exception → no tap, report the reason, stop.
- A tap that cannot be verified (the send control is still visible afterwards) is reported as
  uncertain, not as success; the helper must not tap twice.

## Tests it would need

- Fake gate: allowed runs exactly one tap; denied/cancelled/lockout/enrollment-change/API-below
  do not tap.
- Exactly one matching chat title; zero or two matches abort without tapping.
- Exactly one send control; zero or multiple abort.
- ScreenGate paused for another app/overlay/shade/split screen → no tap.
- Second invocation requires a second fingerprint prompt (no cache).
- Source guards: no typing/paste/clipboard, one send action maximum, no model/planner call,
  no absolute paths or network, no other app packages, helper registered as gated.
- Accessibility source guard: still only `guardedRoot()` reaches a window; no
  `dispatchGesture`/screenshot/clipboard.
- Log test: only the fixed chat label/action/outcome, never message text.
- Instrumented test on an emulator probe screen: one tap, no second tap, refusal on ambiguity.
- Real Firefox web-chat behaviour requires a phone test; not available in CI.
