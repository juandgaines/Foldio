# `snap()` state-snapshot helper

Run `snap` between every numbered Test step. Proves the system is in the right shape after each action — logs prove "an event happened," `snap` proves "the system ended in the expected state."

## Foldio default

Copy into your shell once (or save in `~/.zshrc`):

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
  echo "=== FS: download_cipher_cache (persistent pins) ==="
  adb -s $A shell run-as com.plcoding.foldio ls -la files/download_cipher_cache/ 2>&1 | grep -v '^total\|^d'
  echo "=== FS: upload_temp_cipher (in-flight upload cipher) ==="
  adb -s $A shell run-as com.plcoding.foldio ls -la files/upload_temp_cipher/ 2>&1 | grep -v '^total\|^d'
  echo "=== FS: edit_envelope_cache (warm) ==="
  adb -s $A shell run-as com.plcoding.foldio ls -la cache/edit_envelope_cache/ 2>&1 | grep -v '^total\|^d'
  echo "=== FS: no_backup/edit_temp (plaintext, only plaintext on disk) ==="
  adb -s $A shell run-as com.plcoding.foldio ls -la no_backup/edit_temp/ 2>&1 | grep -v '^total\|^d'
  echo "=== JobScheduler: foldio jobs ==="
  adb -s $A shell dumpsys jobscheduler | grep -A 12 com.plcoding.foldio | head -40
}
```

## Two-device variant

When a Tier 3 cross-device test runs, define both:

```bash
snapA() { A=<A-serial> snap "$@"; }
snapB() { A=<B-serial> snap "$@"; }
```

(or duplicate the function with the serial swapped if your shell doesn't support that override).

## Filtered output

Pass a fileId to focus all queries + `grep` the FS listings — useful when the test creates only one file and you want noise gone:

```bash
snap e227aa5c-687f-46e6-ba6a-ab1354a56979
```

## What each section proves

| Section | Proves |
|---|---|
| `ROOM: downloads` | Persistent-pin row state (versionId, status COMPLETED/DOWNLOADING/EVICTED_REMOTE, byteSize). Empty = no pin. |
| `ROOM: pending_uploads` | Outstanding upload lifecycle. `status` of NEW/INITIATED/UPLOADING/AWAITING_CONFLICT_RESOLUTION. `baseVersionId` is the OCC pin captured at edit time. Empty = no outstanding upload. |
| `ROOM: edit_envelope_cache` | Warm cache rows (lazy refresh, network-leg side effect). |
| `ROOM: conflicts` | Active conflicts (post-409). `kind` = VERSION_CONFLICT / FILE_NOT_FOUND etc. |
| `FS: download_cipher_cache` | Pinned .bin files (one per (fileId, versionId)). Should match Room downloads rows. |
| `FS: upload_temp_cipher` | In-flight upload ciphertext (one per uploadId). Should match Room pending_uploads rows. Empty = no in-flight. |
| `FS: edit_envelope_cache` (warm) | Warm cache .bin files. Should match Room edit_envelope_cache rows. |
| `FS: no_backup/edit_temp` | The ONLY place plaintext exists on disk. Present only during active editing window. |
| `JobScheduler: foldio jobs` | Worker constraint state. Look for `Required constraints: CONNECTIVITY` + whether it's satisfied. Tells you whether a Worker is enqueued + waiting for network. |

## Invariants — what should always be true between steps

- **Every `pending_uploads` row has a matching `upload_temp_cipher/<uploadId>.bin`** until /complete success. If a row exists but the blob doesn't, that's a Gap C orphan or worse — flag it.
- **Every `downloads` row with `status=COMPLETED` has a matching `download_cipher_cache/<fileId>_<versionId>.bin`** with `byteSize` matching the file size on disk. Mismatch = corruption or partial write.
- **`conflicts` row implies `pending_uploads.status = AWAITING_CONFLICT_RESOLUTION` for the same fileId.** ADR-025 — preserve, don't wipe.
- **`no_backup/edit_temp/<docId>` exists only while editor session is open or upload is pending.** A file there with no active edit + no `pending_uploads` row = orphan (24h sweeper will reap).
- **`upload_temp_cipher` is empty after every successful `/complete`** (until Gap E ships — after Phase E this becomes "moves to download_cipher_cache or edit_envelope_cache").

If any invariant breaks between two `snap` calls and the protocol didn't predict it, that's a regression — stop, investigate, file as a fix-loop trigger.

## SQLCipher caveat

`sqlite3 databases/foldio.db` works on Foldio's debug builds today (verified through PR #198 device tests). If a future PR changes the at-rest encryption posture and direct `sqlite3` queries fail with "file is encrypted or not a database":

1. Note in the PR body that direct queries no longer work.
2. Fall back to the `cat` exfiltration pattern per `feedback_android_db_inspection`:
   ```bash
   adb -s <serial> exec-out run-as com.plcoding.foldio cat databases/foldio.db > /tmp/foldio.db
   # then use a SQLCipher-aware tool locally with the passphrase
   ```
3. Or temporarily expose a debug-only Room DAO probe and call it from the app's debug menu.

Default to the inline `sqlite3` approach; only escalate to exfiltration if the inline path stops working.

## iOS equivalent (when iOS device tests are in scope)

iOS doesn't have an `adb`-equivalent for inspecting app sandboxes from a host shell. For iOS:

- **Use Xcode Devices window** → select device → app → "Download Container..." to get the sandbox onto the host.
- Inspect `Documents/upload_temp_cipher/`, `Documents/download_cipher_cache/`, `Library/Caches/edit_envelope_cache/`, the SQLCipher DB.
- BGTask state is harder — use the Xcode console + `BGTaskScheduler.shared.getPendingTaskRequests` in a debug build.

Document iOS-specific commands inline in the PR body's Manual Verification section when the protocol covers iOS — don't try to unify with the Android `snap()` helper.
