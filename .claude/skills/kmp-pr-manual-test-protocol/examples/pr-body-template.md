# PR body template — Manual Verification section

Append this section to the PR body **after** the standard summary / acceptance-criteria block. The example below uses `{{placeholders}}` — replace each one. The structure is fixed; the contents adapt to the PR's surface.

---

## 📱 Manual Verification (strict-scope PR)

> This PR touches {{crypto / Worker / upload / download / on-disk state / OCC / SSE — pick what applies}}. Per memory `feedback_pipeline_verdict_is_not_merge_authorization`, **green pipeline ≠ merge authorization**. Walk this protocol on a real device before approving merge.

### Apparatus

| Item | Value / command |
|---|---|
| Build | `./gradlew :androidApp:assembleDebug` |
| Install on A | `adb -s <A-serial> install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk` |
| Install on B (if two-device) | `adb -s <B-serial> install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk` |
| Verify install timestamp matches your build | `adb -s <serial> shell dumpsys package com.plcoding.foldio \| grep lastUpdateTime` |

> ⚠ `adb install` defaults to the emulator when one is connected — use `-s <serial>` everywhere (memory `feedback_adb_install_targets_emulator_by_default`).

### Continuous logcat tail

Run this in a dedicated terminal per device. Keep it streaming through the whole protocol.

```bash
adb -s <serial> logcat -c
adb -s <serial> logcat --pid=$(adb -s <serial> shell pidof com.plcoding.foldio) | grep -iE \
  "{{calibrated regex — see kmp-pr-manual-test-protocol/examples/logcat-filters.md}}"
```

> ⚠ Note: request **bodies** are NOT in logcat — Ktor `BODY` logging is disabled (OOM risk on chunk uploads per memory `feedback_ktor_body_logging_binary_streams`). All assertions use log tags + Worker terminal state (`SUCCESS` / `RETRY` / `FAILURE`).

### `snap()` state helper

Paste this into your shell once (or save as a `~/.zshrc` function). Run `snap` between every numbered step; pass an optional fileId for filtered output.

```bash
snap() {
  local A=<serial>   # set to your Device A serial
  local F="${1:-}"
  echo "=== ROOM: downloads ==="
  adb -s $A shell run-as com.plcoding.foldio sqlite3 databases/foldio.db \
    "SELECT fileId, versionId, status, byteSize FROM downloads${F:+ WHERE fileId='$F'};"
  echo "=== ROOM: pending_uploads ==="
  adb -s $A shell run-as com.plcoding.foldio sqlite3 databases/foldio.db \
    "SELECT uploadId, fileId, status, baseVersionId, expiresAt FROM pending_uploads${F:+ WHERE fileId='$F'};"
  echo "=== ROOM: edit_envelope_cache ==="
  adb -s $A shell run-as com.plcoding.foldio sqlite3 databases/foldio.db \
    "SELECT fileId, versionId, byteSize FROM edit_envelope_cache${F:+ WHERE fileId='$F'};"
  echo "=== ROOM: conflicts ==="
  adb -s $A shell run-as com.plcoding.foldio sqlite3 databases/foldio.db \
    "SELECT fileId, kind, baseVersionId, theirVersionId FROM conflicts${F:+ WHERE fileId='$F'};" 2>/dev/null
  echo "=== FS: download_cipher_cache ==="
  adb -s $A shell run-as com.plcoding.foldio ls -la files/download_cipher_cache/ 2>&1 | grep -v '^total\|^d'
  echo "=== FS: upload_temp_cipher ==="
  adb -s $A shell run-as com.plcoding.foldio ls -la files/upload_temp_cipher/ 2>&1 | grep -v '^total\|^d'
  echo "=== FS: edit_envelope_cache (warm) ==="
  adb -s $A shell run-as com.plcoding.foldio ls -la cache/edit_envelope_cache/ 2>&1 | grep -v '^total\|^d'
  echo "=== FS: no_backup/edit_temp (plaintext) ==="
  adb -s $A shell run-as com.plcoding.foldio ls -la no_backup/edit_temp/ 2>&1 | grep -v '^total\|^d'
  echo "=== JobScheduler: foldio jobs ==="
  adb -s $A shell dumpsys jobscheduler | grep -A 12 com.plcoding.foldio | head -40
}
```

### Tier 1 — {{Name the change this PR ships}}

| Step | Action | Expected log substring | Expected `snap` delta |
|---|---|---|---|
| **1.1** | {{action}} | `{{log line}}` | `{{state change}}` |
| **1.2** | {{action}} | `{{log line}}` | `{{state change}}` |

Inline commands per step (don't make the maintainer scroll up):

- **1.1**: `{{adb command needed for this step}}`
- **1.2**: `{{adb command needed for this step}}`

### Tier 2 — Adjacent surfaces (regression coverage)

| Step | Action | Expected | Notes |
|---|---|---|---|
| **2.1** | {{adjacent test}} | {{result}} | {{caveat}} |

### Tier 3 — Cross-cutting / two-device (if applicable)

```
[A]                                 [B]
1. open file at V_pre                 1. open same file at V_pre
2. (idle)                             2. modify + save → V_new committed
3. modify + save → 409 expected       3. (idle)
4. ConflictDialog appears             4. (idle)
5. tap "Keep Mine"                    5. SSE delivers A's V_keep
```

Inline diagnostic per step:

- **3.1–3.2** before either device saves: confirm both devices' FIRST `edit open: versionId=<X>` show the SAME X — if they differ, B opened too late, restart.
- **3.3 A**: `edit close: pinned=<V_pre> currentAtClose=<V_pre> → baseVersionId=<V_pre>` then `Worker result SUCCESS`.
- **3.5 A**: A's tail should show `edit close: pinned=<V_pre> currentAtClose=<V_new> → baseVersionId=<V_pre>` (asymmetric — proves OCC pin held) → `RESPONSE 409` → `VersionConflict { currentVersionId=<V_new> }` → `ConflictRepository` upserts conflicts row.

### Cheat sheet — log substring → what it proves

| Substring | Means |
|---|---|
| `edit open: versionId=<X>` | OCC pin set at FIRST decryptToTemp (fix-loop 1s `putIfAbsent`) |
| `edit close: pinned=<X> currentAtClose=<Y> → baseVersionId=<X>` (asymmetric) | OCC pin survived SAF two-fd close (fix-loop 1t); SSE advanced cache mid-edit |
| `refreshItem failed (NO_INTERNET) — falling back to cached row` | Phase I lazy refresh ran offline — expected |
| `edit save-back: transient network failure for <F> — preserving temp` | Fix-loop 1p firing — Worker returned RETRY, temp preserved |
| `RESPONSE 409` + `VersionConflict` | Server detected OCC mismatch; ADR-025 preservation path |
| `ConflictRepository: keepMine` + new `/uploads/initiate` | Fix-loop 1r recovery active |
| `Worker result SUCCESS` (two of them) | Both ExternalEditUploadWorker + UploadWorker completed cleanly |
| `Worker result RETRY` | Worker will retry (NETWORK transient) — not a regression |
| `Worker result FAILURE` while edit was unsaved | **REGRESSION** — fix-loop 1p broke; user edit destroyed |
| `pin elevation` / `elevateWarmToPersistent` | warm → persistent copy on Available offline toggle |
| `JobScheduler ... CONNECTIVITY not met` | Offline → Worker waiting (expected in airplane mode) |

### Known workarounds (active gaps the protocol must work around)

> **{{Gap name}} workaround (until Phase {{X}} ships):** {{description of the workaround the maintainer must apply}}

Example from PR #198:

> **Gap E workaround (until Phase E ships):** today the persistent pin is NOT refreshed after `captureNewVersion`. For any offline-edit-after-save test: between V_new commit and airplane mode, **Settings → Offline Files → un-pin the file → kebab → Available offline ON** to re-pin at V_current. Otherwise offline edit fails with cache miss at V_new.

### Merge gate

- [ ] All Tier 1 steps PASS
- [ ] Tier 2 regression suite PASS
- [ ] Tier 3 (if applicable) PASS
- [ ] No `Worker result FAILURE` observed during any offline-edit scenario
- [ ] `snap` deltas match expected at every checkpoint
- [ ] Maintainer explicit "all test checked we can merge this pr" or equivalent unambiguous confirmation

Per `feedback_pipeline_verdict_is_not_merge_authorization`, **do not `gh pr merge` until the maintainer types the confirmation**. CI green + clean reviews are necessary but not sufficient for this PR.
