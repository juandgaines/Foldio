# 5. File Versioning

## 5.1 Overview

**Problem statement**
Users overwrite files by accident. They also make changes they later want to undo, or upload to a file and only realize afterward that the previous version had something they needed. Without version history, there is no recovery path — the previous state is simply gone.

**Goals**
- Create a new version entry on every upload to an existing file
- Allow users to browse, preview, and restore any past version
- Allow users to pin versions to prevent automatic removal
- Allow users to manually delete specific versions

**Out of scope**
- Automatic merging of conflicting file contents
- Diff views between versions

---

## 5.2 Behavioral Requirements

> **Why this matters:** Users store files they cannot recreate. An accidental overwrite with no recovery path is a permanent loss. Version history gives users a way back from mistakes without requiring them to think about it in advance.

- The system must create a new version entry every time an existing file is uploaded — no prior version is ever silently overwritten
- The system must allow users to view the full version history of any file, showing the timestamp, file size, and originating device per version
- The system must allow users to preview any past version before deciding to restore it
- The system must allow users to restore any past version; restoring creates a new version entry and does not remove any intermediate versions
- The system must allow users to pin a version to protect it from automatic removal
- The system must allow users to manually delete any version they own; manual deletion is the only mechanism by which a version is permanently removed
- The current version of a file may not be deleted directly — it can only be superseded by a new upload or a restore operation

---

## 5.3 Acceptance Checklist

**Version creation**
- [ ] Uploading a new version of an existing file creates a new entry in the version history
- [ ] The previous version remains fully accessible after a new version is uploaded

**Browse version history**
- [ ] Opening the version history for a file lists all versions
- [ ] Each version entry shows the timestamp, file size, and originating device name

**Preview and restore**
- [ ] A past version can be opened in the file viewer before committing to a restore
- [ ] Restoring a past version creates a new version entry at the top of the history
- [ ] All intermediate versions remain intact after a restore

**Pin and delete**
- [ ] Pinning a version protects it from automatic removal
- [ ] A pinned version remains accessible in the version history after cleanup runs
- [ ] A user can manually delete an unpinned, non-current version; it is permanently removed
- [ ] All other versions remain intact after a single version is manually deleted

**Deletion restrictions**
- [ ] Attempting to delete the current version is prevented with a clear explanatory message
- [ ] Attempting to delete a pinned version is prevented with a message explaining it must be unpinned first

---

---

---
