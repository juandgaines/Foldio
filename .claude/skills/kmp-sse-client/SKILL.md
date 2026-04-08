---
name: kmp-sse-client
description: Connect to Server-Sent Events (SSE) endpoints with automatic reconnection. Use when implementing real-time streaming, SSE clients, or live event feeds in Android or KMP.
---

# KMP Server-Sent Events (SSE) Client

Patterns for building SSE clients in Kotlin Multiplatform for server-initiated push notifications and real-time data synchronization using Ktor's built-in SSE plugin.

## SSE vs WebSocket

| Aspect | SSE | WebSocket |
|--------|-----|-----------|
| **Direction** | Server → Client only | Bidirectional |
| **Reconnection** | Native HTTP fallback | Manual implementation |
| **Protocol** | HTTP/1.1 long-polling | RFC 6455 upgrade |
| **Overhead** | Lower (plain text) | Higher (frame headers) |
| **Use case** | Notifications, sync | Real-time messaging |

**Choose SSE when:** Server pushes notifications/updates, client sends data via separate API calls.

## Quick Start

Ktor 3.0+ provides a built-in SSE plugin that handles event parsing, reconnection with Last-Event-ID headers, and automatic keepalive. This is the **primary recommended approach** for most use cases:

```kotlin
// Install in HttpClient config
install(SSE)

// Usage in a service
client.sse("/sync/events") {
    incoming.collect { event ->
        val id = event.id
        val eventType = event.event
        val data = event.data
        val retry = event.retry
    }
}
```

## Architecture Overview

**Two recommended patterns:**

### Pattern A: Ktor SSE Plugin (Primary)
Use Ktor's built-in SSE client plugin for standard SSE streaming. The plugin handles:
- Event parsing (data, event, id, retry fields)
- Reconnection logic with Last-Event-ID support
- Comment lines for keepalive
- Content-Type negotiation
- Automatic backpressure handling

**When to use:** Standard SSE endpoints, server-initiated notifications, real-time data sync.

### Pattern B: Manual SSE Parsing (Fallback)
For advanced cases where the Ktor plugin doesn't fit (e.g., custom streaming needs, non-standard event formats, or integration with legacy systems):

1. **SseConnector** — Low-level HTTP streaming with manual event parsing
2. **SseReconnectionManager** — Network awareness, backoff, Last-Event-ID tracking
3. **SyncClient** — Event processing, database writes

## Key Design Rules

**Ktor SSE Plugin (Primary):**
- ✓ Use Ktor 3.0+ SSE plugin for event parsing
- ✓ Leverage automatic Last-Event-ID header on reconnect
- ✓ Implement custom retry logic via plugin's retry field
- ✓ Handle network state transitions for reconnection
- ✓ Write events to database atomically (single transaction)
- ✓ Emit `SyncStatus` state for UI (syncing, synced, error)

**Manual Parsing (Fallback):**
- ✓ Parse SSE format manually (UTF-8 lines, double newline separation)
- ✓ Support both chunked and non-chunked transfer encoding
- ✓ Implement automatic reconnect with Last-Event-ID header
- ✓ Handle server-sent keepalive (`:` comment lines)
- ✗ Do not process events synchronously on the HTTP thread

**Both Approaches:**
- ✗ Never ignore Last-Event-ID — clients MUST send it on reconnect
- ✗ Do not block the event collection flow on slow database writes

## Event Types

```kotlin
sealed interface SyncEvent {
    data class DataUpdate(val id: String, val data: String) : SyncEvent
    data class Deletion(val id: String) : SyncEvent
    data class SyncComplete(val cursorId: String) : SyncEvent
}
```

## Directory Structure

```
sync/                         # Feature module
  domain/
    <name>SyncService.kt      # Interface
  data/
    sse/
      SseConnector.kt         # Manual parsing (optional/fallback)
      ReconnectionManager.kt  # Network-aware reconnect
      Client.kt               # Event → database pipeline
    di/<name>DataModule.kt
```

## Common Use Case: Upload Progress

SSE is commonly used to report server-side processing progress after a file upload. The client uploads a file via chunked upload (`kmp-chunked-upload`), then subscribes to an SSE endpoint to receive progress updates as the server processes the file. See `kmp-background-task/examples/sse-progress-observation.md` for the complete integration pattern.

## Related Skills

- **kmp-api-service** — HTTP client setup, Ktor configuration
- **kmp-error-handling** — DataError types, Result pattern for network operations
- **kmp-room-database** — Atomic writes, transaction patterns for event persistence
- **kmp-background-task** — Schedule uploads/sync that report progress via SSE
- **kmp-chunked-upload** — Upload files whose server-side processing status is reported via SSE

## See Also

- **examples/sse-template.md** — Complete implementations (Ktor plugin + manual parsing)
- Ktor SSE client docs: https://ktor.io/docs/client-sse.html
- SSE spec: https://html.spec.whatwg.org/multipage/server-sent-events.html
