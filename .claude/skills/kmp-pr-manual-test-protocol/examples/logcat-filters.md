# Logcat filter recipes — calibrated by surface

A focused `grep -iE` is the difference between a useful tail and an empty one. PR #198 mid-test regression: I expanded the regex from ~15 alternations to ~40 trying to cover everything; the resulting pattern matched nothing on real log lines. **Keep regex focused on signals the current protocol checks.** Add new alternations only when a step needs a signal the existing regex misses.

## Baseline (W5' / ADR-026 verified working through PR #198 device tests)

```bash
adb -s <serial> logcat -c
adb -s <serial> logcat --pid=$(adb -s <serial> shell pidof com.plcoding.foldio) | grep -iE \
  "edit open|edit close|edit save-back|preserving temp|VersionConflict|ConflictRepository|keepMine|/uploads/(initiate|complete)|download-url|DownloadRepository|AndroidExternalEditor|SafSaveAs|UnknownHost|Worker result|RESPONSE 4(00|09)"
```

This regex was verified working across Tests 3 (cross-device conflict), 4 (offline edit + conflict), and 5 (deleted-elsewhere) on PR #198. Catches:

| Substring | Catches |
|---|---|
| `edit open` | OCC pin set at `decryptToTemp` (fix-loop 1s) |
| `edit close` | OCC pin asymmetric line at session end (fix-loop 1t) |
| `edit save-back` | Worker handoff + fix-loop 1p transient-network log |
| `preserving temp` | Fix-loop 1p RETRY path |
| `VersionConflict` | OCC mismatch detected client-side |
| `ConflictRepository` | keepMine / saveAsNew / discardLocal flows |
| `keepMine` | Fix-loop 1r `/uploads/complete` without baseVersionId |
| `/uploads/(initiate\|complete)` | Both upload endpoint hits |
| `download-url` | Download presigned URL fetch (cache miss → network) |
| `DownloadRepository` | refreshDownload / queueDownload activity |
| `AndroidExternalEditor` | SAF intent dispatching |
| `SafSaveAs` | SAF `ACTION_CREATE_DOCUMENT` flow (kebab Download) |
| `UnknownHost` | Network failures (offline / DNS) |
| `Worker result` | Both Workers' terminal state (SUCCESS / RETRY / FAILURE) |
| `RESPONSE 4(00\|09)` | HTTP 400 / 409 explicit handling |

## Extension recipes (add only what you need)

**For W5b (resumable download tests)** add:
```
|DownloadWorker|appendPartial|promotePartial|Range: bytes=
```

**For Phase J (SSE-driven refresh tests)** add:
```
|PinnedRefreshScheduler|refresh_budget|ITEM_VERSION_CREATED|EditEnvelopeAligner
```

**For sweeper tests (Gap C, EditEnvelopeSweeper)** add:
```
|EditEnvelopeSweeper|UploadTempSweeper|swept [0-9]+
```

**For pin-elevation tests** add:
```
|pin elevation|elevateWarmToPersistent
```

**For Gap E save-back promotion tests** add:
```
|promoteUploadTempToPersistent|promoteFromUploadTemp|save-back promotion
```

**For biometric / KeyStore tests** add:
```
|MasterKeyStore|MasterKeyVault|BiometricActivityHolder|setUserAuthenticationRequired
```

**For SSE-stream tests** add:
```
|sync/events|SSE.*reconnect|SyncEventDispatcher
```

## Anti-patterns — what NOT to do

### ❌ The over-expanded regex (broke mid-session)

```bash
# DO NOT USE — too many alternations collapsed matching during PR #198 verification
grep -iE "edit open|edit close|edit save-back|preserving temp|refreshItem|writeWarmCache|pin elevation|elevateWarmToPersistent|resolvePlaintext|persistent hit|warm hit|cache miss|decrypted [0-9]+ bytes|pinnedVersionIds|EditEnvelopeAligner|EditEnvelopeSweeper|ExternalEditUploadWorker|UploadWorker|DownloadRepository|DownloadWorker|VersionConflict|ConflictRepository|keepMine|saveAsNew|discardLocal|/uploads/(initiate|complete|abort)|download-url|UnknownHost|SocketTimeout|RESPONSE 4(00|01|09|04)|WM-WorkerWrapper|WM-Processor|JobScheduler.*foldio|AndroidExternalEditor|SafSaveAs|ACTION_CREATE_DOCUMENT|tempCipherStore"
```

Why it fails:
- `[0-9]+ bytes` and `JobScheduler.*foldio` introduce greedy patterns that swallow surrounding alternations.
- `WM-WorkerWrapper` and `WM-Processor` are noise classes that print on every Worker state transition — drowns the signal lines.
- Mixing `(initiate|complete|abort)` with `4(00|01|09|04)` increases backtracking cost; with `--pid` filter feeding ~10-100 lines/sec the regex engine drops matches.

If you genuinely need broader coverage, do **two streams in two terminals**, not one giant regex:

```bash
# Terminal 1 — signal channel (calibrated baseline)
adb logcat --pid=... | grep -iE "edit open|edit close|VersionConflict|Worker result"

# Terminal 2 — system channel (WorkManager + JobScheduler state)
adb logcat | grep -iE "WM-WorkerWrapper|JobScheduler.*foldio" 
```

### ❌ Removing the `--pid` filter

System logcat without PID filtering buries you in non-foldio noise. Always:
```bash
adb -s <serial> logcat --pid=$(adb -s <serial> shell pidof com.plcoding.foldio) | ...
```

If `pidof` returns empty, the app isn't running — launch it via the launcher first; do NOT add `monkey -p ... 1` to the protocol (it bypasses the launch animation and can race with Koin init).

### ❌ Asserting against `RESPONSE 200`

Successful responses log at DEBUG level by default; the protocol's grep won't catch them. Assert against `Worker result SUCCESS` for terminal state, or against the side effect (cache file appeared, Room row updated) via `snap()`.

### ❌ Including Ktor `BODY` lines

Ktor `BODY` logging is permanently disabled for chunk uploads + SSE per `feedback_ktor_body_logging_binary_streams` (OOM risk on multi-MB chunks). The protocol should never assert against request/response bodies — only headers, status, exceptions, and downstream side effects.

## Quick reference — typical line counts per test

| Test | Lines per device |
|---|---|
| Tier 1 single-device happy path | 20-40 |
| Tier 2 regression sweep | 50-100 |
| Tier 3 two-device conflict | 80-150 per device |
| Tier 3 offline + reconnect | 30-60 |

If your tail is showing 0 lines after an action, either (a) regex is wrong, (b) `pidof` returned empty (app crashed?), or (c) the action didn't trigger the expected code path. Check (a) first by replacing the regex with `.` (match anything) — if lines flow, the regex is the issue.
