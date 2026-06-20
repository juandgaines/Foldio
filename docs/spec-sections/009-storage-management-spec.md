# 9. Storage Management

## 9.1 Overview

**Problem statement**
On-device storage is finite. Users need visibility into what the app is consuming and control over what gets cleared. The app must never silently fill the device without warning, and must never make it hard to understand why storage is being used.

**Goals**
- Display a full storage breakdown covering cloud usage and on-device usage
- Warn before an upload is attempted when device storage is low _(⚠ not implemented as written — see §9.2; what ships is post-failure cloud-quota recovery via ADR-031, not a pre-upload device-storage check. Reconciliation decision pending.)_
- Allow users to manually clear specific categories of cached data
- Block uploads when storage is full and explain why

**Out of scope**
- Automatic cloud storage expansion or tier upgrades
- Per-file storage management from within the file browser

---

## 9.2 Behavioral Requirements

> **Why this matters:** Users do not track how much space an app is using unless the app tells them. An app that silently fills the device, or fails an upload without explaining that storage is the reason, creates confusion and erodes trust.

- The system must display a storage breakdown covering: total cloud space used, on-device cache size (decrypt + edit-envelope caches), downloaded (pinned-offline) file size, and overall available device storage. _(Note: in-flight upload temp is stored durably under app data and is not surfaced as a separate "upload queue" category — v1 single-file uploads have no distinct chunk-cache line. `DeviceStorageReport` exposes total/free/foldio/foldioCache/manageOffline/otherApps.)_
- The system must warn the user when on-device storage drops below a safe threshold before an upload is attempted — not after it fails _(⚠ not implemented — only post-failure cloud-quota recovery ships, ADR-031. Reconciliation decision pending.)_
- The system must allow users to manually clear the local app cache (decrypt + edit-envelope caches) without affecting uploaded files or in-flight uploads _(in-flight upload temp lives under app data, not the OS-evictable cache, so "clear cache" never disturbs it — ADR-028)_
- The system must allow users to manually clear previously downloaded files without affecting cloud copies
- The system must allow users to clear all local app data with an explicit confirmation step _(⚠ partial — only "Clear cache" ships, with confirmation; there is no single full-wipe that also clears downloads + database + keystore. Downloaded files are removed separately, per-file. Reconciliation decision pending.)_
- The system must block an upload attempt when cloud storage quota is full and communicate the reason clearly (the device-storage-full case is OS-backstopped — see §9.3)

---

## 9.3 Acceptance Checklist

**Storage breakdown**
- [ ] The storage breakdown shows: cloud usage, downloaded (pinned-offline) files, app cache, and available device storage _(no separate "upload queue" category — in-flight temp is counted under app data)_
- [ ] All values are accurate and up to date (re-measured on demand)

**Low storage warning** _(⚠ not implemented — see §9.2. What ships is post-failure cloud-quota recovery, below. Reconciliation decision pending.)_
- [ ] ~~When device storage is below the warning threshold, a warning is shown before an upload begins — not after it fails~~
- [ ] ~~The user is offered the option to clear space or proceed from the warning~~

**Upload blocked when full** *(cloud quota — the shipped case, ADR-031)*
- [ ] When the cloud storage quota is exceeded, the upload does not begin (`409 STORAGE_QUOTA_EXCEEDED` at `/uploads/initiate`)
- [ ] A clear message explains that storage is the reason the upload cannot proceed
- [ ] The storage breakdown is surfaced alongside the error (quota-recovery overlay) so the user can take action

**Manual cache clearing**
- [ ] Clearing the app cache reduces the decrypt + edit-envelope cache size; it does **not** touch in-flight uploads (stored durably under app data, not the OS-evictable cache)
- [ ] No uploads currently in progress are affected by clearing the cache
- [ ] Cloud copies of completed uploads are unaffected by any local cache clearing
- [ ] Clearing downloaded files removes them from local storage and reduces that category to zero
- [ ] Files cleared from local storage remain fully accessible in the cloud
- [ ] Re-opening a cleared file downloads it again successfully
- [ ] Clearing the cache requires an explicit confirmation step _(⚠ a single full-wipe that also clears downloads + database + keystore is not implemented — downloads are removed per-file. Reconciliation decision pending.)_
- [ ] After confirming, the cache is cleared and cloud data is completely unaffected

---

---

---
