---
name: ac-299-quota-recovery
description: Acceptance criteria delta for #299 quota-exceeded upload recovery; 67 ACs, 6 regression risks, 2 BLOCKER backend-doc gaps
metadata:
  type: project
---

Issue #299 — Quota-Exceeded Upload Recovery delta ACs produced 2026-06-14.

Output at `docs/pending/299-quota-recovery-delta.md`.

67 additive ACs across: 409-details parsing (AC-Q001–007), full/reclaimable branching (AC-Q008–011), Storage Full dialog (AC-Q012–016), Active Uploads sheet (AC-Q017–025), per-device cancel confirm (AC-Q026–029), cancel-all confirm (AC-Q030–032), loop-DELETE logic (AC-Q033–035), snackbars (AC-Q036–039), UPLOAD_CANCELLED SSE (AC-Q040–049), deviceName on initiate (AC-Q050–053), Free-up-space nav (AC-Q054–055), manual re-pick (AC-Q056–057), GET /uploads wiring (AC-Q058–062), QuotaRecoveryViewModel (AC-Q063–066), cross-cutting (REL/SEC/OFF/PERF/DUR).

**6 Regression risks:**
- REG-001 HIGH: `UploadError.StorageQuotaExceeded` data object → data class breaks when-branches in `UploadErrorToUiText.kt:47`, `UploadMapper.kt:46,81`, and `UploadErrorToUiTextTest.kt:86`.
- REG-002 HIGH: `toErrorCode()` persistence string "STORAGE_QUOTA_EXCEEDED" must not change — only pattern syntax needs updating.
- REG-003 HIGH: `SyncEventDispatcher.handle()` exhaustive when will fail to compile until `SyncEvent.UploadCancelled` branch is added. Both files must change in the same PR slice.
- REG-004 MEDIUM: `cancelRemote` vs existing `cancel()` — must not call WorkManager for other-device sessions.
- REG-005 LOW: `InitiateUploadRequest.build()` new param ordering — append after `overwrite` to avoid positional call breaks.
- REG-006 MEDIUM: Existing `UPLOAD_CANCELLED` SSE (PARENT_DELETED) silently ignored today; after this change it will actively cancel local uploads — intentional but must be tested.

**2 BLOCKER backend-doc gaps:**
1. `GET /uploads` (list endpoint) is ABSENT from `docs/backend-api/04-upload-flow.md` and the index Quick Reference. `ActiveUploadDto` field list cannot be validated — request doc update before wiring.
2. `409 STORAGE_QUOTA_EXCEEDED` `details` object is ABSENT from `docs/backend-api/09-errors.md` (shows `details: —`). Field names quotaBytes/storedBytes/reservedBytes/requestedBytes/reclaimableBytes cannot be confirmed from docs alone.

**Additional partial gaps:**
- `DELETE /uploads/{id}` quota-release + USER_CANCELLED SSE not documented for direct-delete path (only PARENT_DELETED is documented).
- `deviceName` on `POST /uploads/initiate` not documented (only on `/complete`).

[[ac_r5_2c_upload_worker]] [[ac_w5a_2_transfers_feed]]
