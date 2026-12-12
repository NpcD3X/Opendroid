# Page text scrub

`GET_SCREEN_TEXT` still reaches the model during the run, but the page's text is no
longer stored in the plan row, task history or action log.

## Design

- **Model still sees it, fenced.** The step result stays in the in-memory plan while the
  task runs. `buildReEvalInput` wraps step results in the existing `UntrustedText` fence,
  so the page reaches the re-check only as fenced data. This path is unchanged.
- **Stored plan row.** `PlanPrivacy` now treats `GET_SCREEN_TEXT` like the file-read result:
  the stored copy's result becomes `Page text: <n> characters`. The page text is also
  added to the redaction secrets, so a later step that echoes it is scrubbed. The in-memory
  result is kept after the step (`forgetStepSecrets` only retires the text, it does not
  replace the result in memory), so the re-check still receives the text.
- **Task history.** `ExecutionHistoryPrivacy.sanitizeResult` replaces a `GET_SCREEN_TEXT`
  result with `Page text: <n> characters` before it is logged. No page text reaches the
  task-history row.
- **Action log.** The action log's detail stays empty for `GET_SCREEN_TEXT`; the text is
  never written there. Covered by a test.
- **No other behaviour change.** Commands, confirmations, fencing, prompts and the live
  action result are unchanged.

## Verified

- Unit tests: stored plan row has only the count; task history has only the count; the
  action log has no page text; the re-check input still carries the page inside the fence.
- CI is the compiler and test runner.

## NOT verified

- No phone run; the scrub is exercised in JVM unit tests only.
- No test drives the whole `AgentLoop` + Room stack; the plan-row test uses the real
  `PlanRepository`/`PlanPrivacy`, and history uses the sanitizer directly.
- Chat summaries still show the page with the `Page text` badge (existing behaviour); that
  message remains in the conversation table, just not in long-term memory.

## Existing gaps noticed (not fixed here)

- `TYPE_TEXT` content is redacted by the same paths; nothing else was touched.
- The plan row remains unencrypted until plan PR 9; the scrub keeps page text out, not
  all metadata.

## Page text in the chat (build/no-page-text-in-chat)

The `Page text` chat summary is no longer saved to the conversations table.

- **Shown live:** `ConversationRepository.insertWithLiveText` keeps the full summary in
  memory (a map keyed by message id) and the chat flow shows it instead of the stored row.
- **Stored:** only `Page text read: N characters` (badge `System`) is written to the table.
  The model's chat history (`getLastMessages`) reads the table, so it also sees only that line.
- **Gone:** the live text is dropped when the user switches to another chat, starts a new chat,
  deletes a chat, clears a chat or all history, and when the app process ends.
- **What the user loses:** reading the page text again after leaving that chat or restarting
  the app. The chat then shows only the character count. (Run the task again to read the page.)
- **Not covered:** `File text` summaries (what the agent read from its own folder) are still
  stored in full; the folder's file stays the source. The spoken text and the on-screen
  "speaking" state still carry the summary while it is spoken (memory only).
