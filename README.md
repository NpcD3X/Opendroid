# OpenDroid (personal fork) - on hold

**Status: on hold since December 2026.** This is a personal project, not a product. There are no releases and no support.

## What this is

A personal, security-hardened fork of [JMAN730/opendroid](https://github.com/JMAN730/opendroid). I wanted to find out how far an AI agent on an Android phone could be locked down: a model plans a task, and the app carries it out in one allowed app (Firefox) through Android's accessibility service, with the strongest privacy and security I could get.

## What was changed from the original

- Every task needs a fingerprint on the exact plan shown, and the plan is checked again before each step.
- The agent can only work inside Firefox. It pauses and reads nothing if anything else is on screen, and stops after 60 seconds or when the screen locks.
- Seven permissions only. No storage, contacts, SMS, calls or microphone.
- The only network destination is openrouter.ai, over https.
- Its only folder is a small private agent folder inside the app, with plain-text files and no overwriting.
- Page text is shown live and is not stored. Secrets live in the Android Keystore.
- Builds, tests and signing run in GitHub Actions, and signing needs my manual approval.

## Where it stopped

Everything above was built and passes its tests, but it has been tried on only one phone. In that test the install, the permissions, the fingerprint gate and the pause behaviour worked, but the search step could not find Firefox's address bar, so the main task (several searches and a summary) never completed. Database encryption and other items are designed but not built. See docs/AUDIT-NOTES.md for the full list of open and unverified items.

## Please do not rely on it

It has not been audited by anyone else. Do not install it on a phone that holds data you care about. It is kept public so the work can be read, not so it can be used.

## Read more

- docs/INSTALL-CHECKLIST.md - install and phone test list
- docs/FINGERPRINT-GATE.md - how the fingerprint approval works
- docs/INVENTORY.md - permissions, hosts, storage and dependencies
- docs/AUDIT-NOTES.md - open items and unverified claims

## Licence and credit

Apache License 2.0 (see LICENSE). Based on OpenDroid by JMAN730; the original copyright and licence are kept, and the changes in this fork are mine.
