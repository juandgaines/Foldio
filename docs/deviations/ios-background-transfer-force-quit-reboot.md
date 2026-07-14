# DEV-ios-transfer-001: iOS background transfers do not survive user force-quit or device reboot

**Date:** 2026-07-14
**Spec:** 014-reliability-spec.md (§ "Uploads survive app kill and device restart"; cross-cutting Reliability requirement)
**Severity:** Moderate
**Timeline:** Future Consideration (iOS platform limitation — no reconciliation possible)
**Related:** ADR-035 (iOS background upload/download via background `URLSession`)

## Spec Says

`014-reliability-spec.md` and the cross-cutting Reliability requirement state that uploads
must survive app kill and device restart: "Uploads survive app kill and device restart."
The implied contract is that an in-flight transfer resumes and completes without further
user action after the app is killed or the device reboots.

## Implementation Does

iOS moves upload/download bytes out-of-process via a background `URLSession`
(`nsurlsessiond`), per ADR-035. This survives **OS-initiated** app suspension and
termination (memory pressure / jetsam) — the daemon carries the bytes and relaunches the
app into the background to finalize. It does **not** survive two cases:

- **User force-quit** (swipe the app away in the app switcher): iOS cancels all background
  `URLSession` transfers for that app and will not relaunch it.
- **Device reboot**: iOS background `URLSession` transfers do not persist across a reboot;
  iOS provides no boot-completed relaunch for them.

In both cases the durable cursor (`pending_uploads.lastSuccessfulChunk` / the `downloads`
row) survives, so the transfer **resumes from its last checkpoint when the user next opens
the app** — but not autonomously in the background as the spec's wording implies.

## Reason

This is an iOS platform behavior, not a defect. Unlike Android WorkManager — which survives
force-stop and reschedules pending work on `BOOT_COMPLETED` — iOS exposes no API,
entitlement, or configuration that relaunches an app or continues a background `URLSession`
after user force-quit or reboot. A background `URLSession` handed to `nsurlsessiond` is the
only out-of-process transfer mechanism iOS offers, and these two limits are inherent to it.
See ADR-035 § "Platform limits (documented so they are not re-litigated)".

## Impact

- **Android is unaffected** — WorkManager Workers survive both force-stop and reboot and
  re-run autonomously, so the spec contract holds fully on Android.
- **No data loss on iOS** — the durable per-chunk / per-file cursor persists, so nothing is
  re-uploaded from scratch and no bytes are lost; the transfer simply pauses until the next
  app open, where the foreground resume scan restarts exactly one chain from the cursor.

## Resolution Plan

Permanent on iOS — no reconciliation is possible without a platform capability Apple does
not provide. Mitigation already shipped: durable cursors + a foreground resume scan
(`resumeUploads()` / `resumeDownloads()`) so an interrupted transfer continues from its last
checkpoint the moment the user reopens the app. Revisit only if Apple introduces a
force-quit/boot-survivable background transfer API.
