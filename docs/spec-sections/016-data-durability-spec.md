# 16. Data Durability

## 16.1 Overview

**Problem statement**
Files are irreplaceable. The system's most fundamental obligation is to never lose user data silently. No automatic process — eviction, pruning, sync — may permanently remove any file or version without explicit user action.

**Goals**
- Version history is never automatically deleted from the server
- Local eviction removes cached bytes only — version records are always retained
- Conflict resolution always preserves at least one full copy
- User-initiated deletion is the only permanent removal mechanism

**Out of scope**
- Automatic recovery from corrupted server-side storage (outside the client's control)

---

## 16.2 Behavioral Requirements

> **Why this matters:** Version history only has value if it is complete. A system that loses versions through cache eviction, automatic pruning, or a sync race condition gives users a false sense of safety — they think their history is intact until the moment they need it and it is gone.

- No file version may be silently removed by the system — history must be preserved on the server regardless of what the device chooses to clear locally
- Local storage management may remove locally cached file content to reclaim space, but must never remove the record that those versions exist or prevent them from being re-accessed on demand
- The user may explicitly delete any version they own; this is the only mechanism by which a version is permanently removed
- The current version of a file cannot be deleted without first superseding it via upload or restore
- Conflict resolution must always result in at least one fully recoverable copy — the system never discards user data without explicit user confirmation
- Choosing any resolution option in a conflict must never produce a state where no copy is recoverable

---

## 16.3 Acceptance Checklist

**Local eviction vs version records**
- [ ] After local cache eviction runs, the version history for affected files still shows all versions
- [ ] A version whose local bytes were evicted can be re-downloaded on demand
- [ ] No version record is removed by the eviction process — only local bytes are cleared

**User-initiated deletion**
- [ ] Manually deleting a version permanently removes it from the version history
- [ ] All other versions of that file remain fully intact after a single version is deleted

**Conflict durability**
- [ ] Both the local and remote versions of a conflicted file are accessible and previewable before the user makes a resolution choice
- [ ] After resolving a conflict by any method (keep local, keep remote, keep both), at least one full copy of the file is accessible and downloadable
- [ ] No resolution choice produces a state where neither copy can be recovered

---

*Foldio Feature Specification — Draft by Juan*

---

*Foldio Behavioral Requirements & Acceptance Checklist — Draft by Juan*
