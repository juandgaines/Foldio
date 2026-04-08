# ADR-003: Upload Progress Reported via SSE from Server

**Date:** 2026-04-08
**Status:** Accepted
**Specs:** 003 (Upload/Download), 006 (Multi-Device Sync), 014 (Reliability)

## Context

The chunked upload skill tracked progress locally (Room DB → Flow → ViewModel). But in Foldio, the server processes uploaded files after receiving all chunks (e.g., indexing, thumbnail generation). The UI needs to show both upload progress AND server-side processing progress.

## Decision

Articulate three skills into a dependency chain:

```
Background Task (WorkManager/BGTask)
  → Chunked Upload (sends file chunks)
    → Server processes file
      → SSE reports processing progress
        → ViewModel merges local + server status
```

- **kmp-background-task** is the orchestrator — wraps upload lifecycle
- **kmp-chunked-upload** handles file splitting and chunk transfer
- **kmp-sse-client** receives server-side processing events (Processing, Complete, Failed)
- ViewModel combines both flows into unified `OverallUploadStatus` (Uploading → ServerProcessing → Complete)

Created `kmp-background-task/examples/sse-progress-observation.md` as the integration example. All three skills now cross-reference each other.

## Alternatives Considered

- **Polling for server status:** Higher latency, more battery/network usage
- **Local-only progress:** Can't show server-side processing stages
- **WebSocket for progress:** Over-engineered for one-directional server → client updates

## Consequences

- Users see real-time processing stages ("Indexing...", "Generating thumbnails...")
- Upload is considered "complete" only after server confirms processing
- Requires SSE endpoint: `GET /uploads/{uploadId}/progress`
- ViewModel handles two sequential observation phases (local upload, then SSE)
