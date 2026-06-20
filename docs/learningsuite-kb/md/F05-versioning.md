# F05 — File Versioning

**Purpose.** Give users a recovery path from accidental overwrites via a complete version history. *(API: see A04.)*

## How versions are created
- Uploading a file whose name matches an existing file in the same folder creates a **new version**; the previous version stays fully intact. No prior version is ever silently overwritten.

## Browsing & restoring
- View the full version history per file, newest first, showing each version's upload timestamp, file size, originating device name, pin state, and which version is current.
- Preview any past version before deciding to restore it.
- **Restore** any past version: this creates a *new* version entry at the top and advances the "current" pointer. Intermediate versions remain intact (restore is non-destructive). Other devices are notified of the change.

## Pinning & deletion
- **Pin** a version to protect it from removal; unpin to allow removal again.
- **Delete** any owned version that is *not current and not pinned* — this is the only way a version is permanently removed.
- The current version cannot be deleted directly (it must first be superseded by a new upload or a restore). Deleting a pinned version requires unpinning first. Both are blocked with a clear message.
- **Bulk cleanup** deletes all non-current, non-pinned versions of a file in one action (behind a confirmation), and reports how many were removed. Pinned and current versions are untouched.

## Retention guarantees
- Version history is **never auto-deleted** by the system — no pruning, eviction, or sync ever removes versions on the server.
- Deleting a file cascades to remove all of its versions and their stored bytes (no orphans).
- Local cache eviction reclaims cached bytes only; version *records* are retained and can be re-downloaded on demand.

## Storage note
- All versions count toward the account storage quota (see F09). An upload that would exceed the quota is rejected when the upload session is initiated.
- Each version carries its own encryption key (see F10); restoring or copying a version reuses the original encrypted bytes, so no re-encryption is needed and the restored content is bit-identical.
