---
name: kmp-file-sync
description: Synchronize local and remote data with optimistic concurrency control. Use when implementing offline-first sync, conflict resolution, or bidirectional data sync in Android or KMP.
---

# KMP File Synchronization (OCC)

Patterns for bidirectional file sync with Optimistic Concurrency Control (OCC) conflict resolution.

## Architecture

**Three-layer design:**
1. **FileRepository** — OCC read/write, baseVersionId tracking
2. **FullSyncManager** — cursor-based pagination, batch inserts
3. **ConflictResolver** — last-write-wins vs. merge strategies

## Optimistic Concurrency Control (OCC)

OCC prevents lost updates without locks by:

1. **Read:** include `baseVersionId` in client state
2. **Modify:** client edits locally
3. **Write:** POST with `baseVersionId` — server rejects if changed
4. **Conflict:** client fetches latest, merges, retries with new baseVersionId

**Example flow:**
```
Read: {id: "file-1", content: "v1", baseVersionId: "abc123"}
Modify: content = "v2"
Write: POST {id, content: "v2", baseVersionId: "abc123"}
  → Server: baseVersionId matches? Yes → Save, return new baseVersionId "abc124"
  → Server: baseVersionId matches? No → Conflict error, return latest
```

## Conflict Resolution Strategies

| Strategy | When to Use | Trade-offs |
|----------|-------------|-----------|
| **Last-Write-Wins** | Simple edits (flags, preferences) | May lose updates |
| **Merge (3-way)** | Text documents, logs | Requires base version |
| **User Chooser** | Important content (team docs) | UX overhead |
| **Append** | Chat, events, immutable data | Not for mutations |

## Key Design Rules

- ✓ Fetch baseVersionId on every read
- ✓ Persist baseVersionId in Room alongside data
- ✓ Implement 3-way merge for documents
- ✓ Emit `SyncAction.ConflictDetected` to ViewModel
- ✓ Use cursor pagination for sync (not offset)
- ✓ Batch inserts in single Room transaction
- ✗ Do not skip baseVersionId checks
- ✗ Do not auto-resolve without user involvement for critical data
- ✗ Do not use offset-based pagination (fragile)

## SyncStatus Enum

```kotlin
enum class SyncStatus {
    IDLE, SYNCING, SYNCED, CONFLICT, ERROR
}

sealed interface ConflictResolution {
    data class AcceptRemote(val remoteData: FileData) : ConflictResolution
    data class AcceptLocal(val localData: FileData) : ConflictResolution
    data class Merged(val mergedData: FileData) : ConflictResolution
}
```

## Directory Structure

```
core/
  data/
    sync/
      FileRepository.kt
      ConflictResolver.kt
      SyncModels.kt
    database/
      SyncDao.kt
<name>/
  presentation/
    sync/
      SyncViewModel.kt
      SyncScreen.kt
```

## See Also

- **examples/sync-patterns.md** — Full FileRepository + ConflictResolver implementation
- **kmp-error-handling** — Custom `Result<D, E>` type used throughout (not Kotlin's `kotlin.Result`)
- **kmp-api-service** — HTTP extensions that return `Result<T, DataError.Remote>`
- **kmp-room-database** — Persisting sync state and file data in Room
- **kmp-sse-client** — Server-sent events for real-time sync notifications
- OCC paper: "Concurrency Without Locking" (optimistic techniques)
- Conflict-free replicated data types (CRDTs) for inspiration
