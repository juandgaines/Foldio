---
name: ac_settings_storage_redesign
description: AC document for Settings/Storage/Offline/Change-Password redesign — 6 units, 1 hard conflict, 3 ambiguous, Units 4+5 device-test-gated
metadata:
  type: project
---

6 work units, ~90 ACs. Output at `docs/acceptance-criteria/AC-settings-storage-redesign.md`.

**[CONFLICT-1] Change-pw snackbar over-promises — HARD CONSTRAINT.**
Backend `POST /auth/password-change` is phase-1 only (202 Accepted + email); the password is staged, not live. The success snackbar wording MUST say "Check your email to confirm" — NOT "Master password changed". This is a blocker on the snackbar string resource choice.

**[AMBIGUOUS-1]** Exact dirs for `DeviceStorageReport.foldioCacheBytes` — confirm with platform devs: `cacheDir/decrypt_cache` + `EditEnvelopeCacheStore` warm cache + `noBackupFilesDir/edit_temp`. Must not double-count with `CacheManager.cacheSizeBytes`.

**[AMBIGUOUS-2]** `otherAppsBytes` derivation on Android = `total - free - foldio - foldioCache` (inferred; no cross-uid API). Must be explicit in KDoc. Floor at 0 to avoid negative values.

**[AMBIGUOUS-3]** Segmented bar extended colors need light/dark variants from designer before Unit 2 can be visually complete.

**Device-test gates:** Units 4 (version label) and 5 (cache-vs-download fix) require explicit physical-device confirmation before merge per project policy.

**Issues in scope:** #162 (closed by Unit 2), #71 (closed inline by Unit 1), #145 (flagged as follow-up, NOT in scope for Unit 3), #247 (change-pw deep-link, NOT in scope for Unit 6).

Related to [[ac001_auth_sessions]], [[project_spec_overview]].
