# 9. Storage Management

## 9.1 Overview

**Problem statement**
On-device storage is finite. Users need visibility into what the app is consuming and control over what gets cleared. The app must never silently fill the device without warning, and must never make it hard to understand why storage is being used.

**Goals**
- Display a full storage breakdown covering cloud usage and on-device usage
- Warn before an upload is attempted when device storage is low
- Allow users to manually clear specific categories of cached data
- Block uploads when storage is full and explain why

**Out of scope**
- Automatic cloud storage expansion or tier upgrades
- Per-file storage management from within the file browser

---

## 9.2 Behavioral Requirements

> **Why this matters:** Users do not track how much space an app is using unless the app tells them. An app that silently fills the device, or fails an upload without explaining that storage is the reason, creates confusion and erodes trust.

- The system must display a storage breakdown covering: total cloud space used, on-device cache size, downloaded file size, upload queue size, and overall available storage on the device
- The system must warn the user when on-device storage drops below a safe threshold before an upload is attempted — not after it fails
- The system must allow users to manually clear the upload chunk cache without affecting uploaded files
- The system must allow users to manually clear previously downloaded files without affecting cloud copies
- The system must allow users to clear all local app data with an explicit confirmation step
- The system must block an upload attempt when device storage is full and communicate the reason clearly

---

## 9.3 Acceptance Checklist

**Storage breakdown**
- [ ] The storage breakdown shows five categories: cloud usage, downloaded files, upload queue, app cache, and available device storage
- [ ] All values are accurate and up to date

**Low storage warning**
- [ ] When device storage is below the warning threshold, a warning is shown before an upload begins — not after it fails
- [ ] The user is offered the option to clear space or proceed from the warning

**Upload blocked when full**
- [ ] When device storage is completely full, an upload attempt does not begin
- [ ] A clear message explains that storage is the reason the upload cannot proceed
- [ ] The storage breakdown is surfaced alongside the error so the user can take action

**Manual cache clearing**
- [ ] Clearing the upload chunk cache reduces the upload queue size to zero
- [ ] No uploads currently in progress are affected by clearing the chunk cache
- [ ] Cloud copies of completed uploads are unaffected by any local cache clearing
- [ ] Clearing downloaded files removes them from local storage and reduces that category to zero
- [ ] Files cleared from local storage remain fully accessible in the cloud
- [ ] Re-opening a cleared file downloads it again successfully
- [ ] Clearing all local data requires an explicit confirmation step
- [ ] After confirming a full clear, all local categories are cleared and cloud data is completely unaffected

---

---

---
