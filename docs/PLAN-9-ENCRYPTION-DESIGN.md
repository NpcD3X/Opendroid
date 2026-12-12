# PLAN 9 — encryption design (proposal, not implemented)

Status: **proposal**. Nothing in this document is built. No dependency, Gradle, manifest or
code change is part of this note.

Goal: encrypt the Room database and `filesDir/agent_folder/` at rest, without changing the
app's current guarantees (Firefox-only actions, per-step confirmation, fingerprint gate,
30-day action log).

## Where the data is today

See `docs/INVENTORY.md`. In short:

- Room DB `opendroid_database` (version 11) is plaintext, including `conversations`, `plans`,
  `task_history`, `memories`, `crash_logs` and legacy social/habit tables.
- `filesDir/agent_folder/` files are plaintext.
- `filesDir/action_log/` and `filesDir/request_audit.jsonl` are plaintext metadata logs.
- Provider keys/profile/sensitive memory are already AES-256-GCM envelopes in SharedPreferences
  using Android Keystore (`KeystoreSecretStorage.kt`), not database encryption.

## Option A — app-level encryption with the existing Keystore code

What: keep SQLite as-is, encrypt selected values before storing and decrypt on read, using the
existing `KeystoreSecretRecords` envelope format. For the agent folder, encrypt each file's
content as an envelope (IV + ciphertext) and write it atomically.

Costs:
- **No new dependency and no new checksums.** Reuses `AndroidKeyStoreAeadCipher`.
- Database schema stays identical; only the bytes in selected columns change. A migration
  must re-encrypt every existing row in place (or copy tables).
- Only the chosen columns/fields are encrypted. Table names, row counts, timestamps and
  unencrypted fields remain visible. A message inside `conversations.text` can be encrypted,
  but the plan JSON/params structure and foreign keys still leak.
- Queries cannot filter/sort on encrypted fields; every read must decrypt first.
- Risk of double encryption and of partial writes during migration; needs a clear envelope
  version per value.
- The existing cipher key is deliberately **not** user-authentication-bound
  (`KeystoreSecretStorage.kt:97-99`), because background requests need it; this stays true.
- Migration failure leaves a mix of plaintext/encrypted rows unless a transaction/backup
  strategy is used.

Agent folder with Option A:
- Encrypt whole file content as one AES-GCM envelope (max 64 KB), keep the file name and size
  as today (name/size leak). Atomic temp-file + move already exists in `AgentFolder.kt`.
- Migration: read each plaintext `.txt`/`.md`, write envelope to temp, rename; rollback would
  need a copy or a version marker.
- Failure modes: missing/invalidated Keystore key → all files unreadable; a corrupt envelope
  must fail closed; no plaintext fallback.

## Option B — SQLCipher (database-encryption library)

What: use a SQLCipher-backed SQLite driver so the whole database file (and its WAL/journal) is
encrypted, with the passphrase wrapped by the Android Keystore.

Costs:
- **NEW DEPENDENCY, needs approval and new verification checksums**: e.g.
  `net.zetetic:sqlcipher-android:<version>` plus its SQLite driver integration. This is
  exactly the kind of change the current rules forbid without an explicit decision.
- App size grows (native SQLCipher libraries per ABI).
- Migration from the existing plaintext DB is a real project: `sqlcipher_export()`/attach or an
  export/re-import of every table, preserving Room's schema version 11 and all migrations.
  A failed migration can leave the app without a readable DB unless a verified backup/rollback
  is kept.
- Key management: a random passphrase stored as a Keystore-wrapped value (no user prompt), with
  a versioned record. Losing/corrupting the wrapped key means the database is unrecoverable;
  no plaintext fallback. Key rotation needs a full rekey.
- Room/AGP/SQLCipher version compatibility and 16 KB page-size support must be verified; CI
  only has unit/instrumented tests, no phone.
- Performance and backup/restore behaviour (including `allowBackup=false`) need testing.

Agent folder under Option B: SQLCipher does not cover the folder. It still needs Option A's
file envelope (or a separate encrypted container format). There is no well-maintained,
dependency-free full-folder encryption API for app-private files.

## Recommendation (proposal)

1. **Agent folder:** Option A. Encrypt file content with the existing Keystore envelope helper,
   keep the 64 KB/100/5 MB limits, keep names/sizes visible, migrate plaintext files atomically
   with a version marker, and fail closed on any key/cipher error. No new dependency.
2. **Database:** **Option B (SQLCipher)** if a new dependency is approved, because selective
   column encryption does not protect the whole DB file and is easy to get wrong across
   migrations. If no dependency is approved, do **not** half-encrypt the DB; instead document
   the residual plaintext DB as an accepted gap. A partial Option A for a few columns is not a
   substitute for at-rest database encryption.
3. Keep `action_log` and `request_audit.jsonl` out of scope unless the owner wants them
   encrypted too; they contain metadata only, but still plaintext.

## Tests this design would need

Database:
- Plaintext DB at version 11 with representative rows → migrate to encrypted DB → every table/
  row readable and unchanged in meaning; schema version/migrations still pass.
- Interrupted/failed migration leaves a readable, consistent state (rollback) and does not
  silently drop tables.
- Wrong/missing passphrase and corrupted DB fail closed with a clear recovery path; no plaintext
  fallback.
- WAL/journal files created by the encrypted driver contain no readable plaintext markers.
- Room schema/migration tests continue to pass; export/import tests for backup.
- Performance sanity on a large conversation/task-history table.
- Instrumented test on API 26 and 36 with the real Keystore-wrapped key (no enrolled biometric
  is needed if the key is not auth-bound).

Agent folder:
- Round trip through the encrypted helper; changed ciphertext/token fails.
- Existing plaintext files migrate once; second open does not double-encrypt.
- Interrupted migration leaves either the original or the encrypted version, never a truncated
  file; temp files are cleaned or ignored.
- Missing/invalidated key refuses reads/creates with a plain message; no plaintext fallback.
- Names/sizes/caps, symlink/path checks and atomic create still hold after encryption.
- No plaintext content appears in the file bytes or in the action log.

Source guards:
- Tests that fail if folder writes bypass the encryption helper, if a DB builder without the
  chosen encryption is added, or if a plaintext fallback path appears.
