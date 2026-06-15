package com.plcoding.foldio.sync.data

import com.plcoding.foldio.conflicts.domain.ConflictKind
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.UploadCancellationReason
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Pins UPG-R4 mapper contract:
 *
 *  - All 9 pre-R4 event types still parse when `typedPayload: null` is on the wire
 *    (UPG-R4-003 / regression risk AC-006-143).
 *  - The 3 new spec-015+ events (`ITEM_OPERATION_FAILED`,
 *    `FILE_VERSION_CONFLICT_DETECTED`, `FILE_VERSION_CONFLICT_RESOLVED`) map to
 *    named domain subtypes — never `Unknown` for well-formed wire payloads
 *    (UPG-R4-004 / -008 / -012, regression risk AC-006-010 lastEventId cursor).
 *  - `typedPayload` is preferred when both fields are populated; legacy `payload`
 *    is the fallback when only it is present (UPG-R4-002 + alias-window contract).
 *  - The `else -> Unknown` safety valve still catches unknown event types
 *    (UPG-R4-026 / ERR-001).
 *
 * Decodes each wire JSON through `SyncEventDto.serializer` exactly as
 * `KtorSyncRepository.parseToDomain` does, so the round-trip exercises both the
 * DTO `typedPayload: JsonElement?` change AND the mapper's per-event branches.
 */
class SyncEventMapperTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private fun parse(raw: String): SyncEvent =
        json.decodeFromString(SyncEventDto.serializer(), raw).toDomain()

    // region Pre-R4 events still parse with typedPayload: null on the wire -------

    @Test
    fun `ITEM_CREATED still parses when typedPayload is null`() {
        val event = parse(
            """
            {
              "eventId": 1,
              "eventType": "ITEM_CREATED",
              "itemId": "uuid-1",
              "operationId": null,
              "parentId": "parent-1",
              "payload": null,
              "typedPayload": null,
              "timestamp": "2026-05-12T10:00:00Z"
            }
            """.trimIndent()
        )

        assertTrue(event is SyncEvent.ItemCreated, "expected ItemCreated, got $event")
        assertEquals("uuid-1", event.itemId)
        assertEquals("parent-1", event.parentId)
        assertEquals("1", event.eventId)
    }

    @Test
    fun `ITEM_UPDATED still parses when typedPayload is null`() {
        val event = parse(
            """{"eventId":2,"eventType":"ITEM_UPDATED","itemId":"uuid-2","typedPayload":null}"""
        )
        assertTrue(event is SyncEvent.ItemUpdated)
        assertEquals("uuid-2", event.itemId)
    }

    @Test
    fun `ITEM_DELETED still parses when typedPayload is null`() {
        val event = parse(
            """{"eventId":3,"eventType":"ITEM_DELETED","itemId":"uuid-3","typedPayload":null}"""
        )
        assertTrue(event is SyncEvent.ItemDeleted)
        assertEquals("uuid-3", event.itemId)
    }

    @Test
    fun `FULL_SYNC_REQUIRED still parses when typedPayload is null`() {
        val event = parse(
            """{"eventId":4,"eventType":"FULL_SYNC_REQUIRED","payload":"{}","typedPayload":null}"""
        )
        assertTrue(event is SyncEvent.FullSyncRequired)
        assertEquals("4", event.eventId)
    }

    @Test
    fun `SESSION_REVOKED still parses when typedPayload is null`() {
        val event = parse(
            """{"eventId":5,"eventType":"SESSION_REVOKED","typedPayload":null}"""
        )
        assertTrue(event is SyncEvent.SessionRevoked)
    }

    // region #299 UPLOAD_CANCELLED -------------------------------------------

    @Test
    fun `UPLOAD_CANCELLED PARENT_DELETED parses every field from typedPayload`() {
        val event = parse(
            """
            {
              "eventId": 20,
              "eventType": "UPLOAD_CANCELLED",
              "itemId": "u-1",
              "payload": null,
              "typedPayload": {
                "_type": "UploadCancelled",
                "uploadId": "u-1",
                "parentId": "p-1",
                "fileName": "report.pdf",
                "reason": "PARENT_DELETED"
              },
              "timestamp": "2026-06-14T10:00:00Z"
            }
            """.trimIndent()
        )

        assertTrue(event is SyncEvent.UploadCancelled, "expected UploadCancelled, got $event")
        assertEquals("u-1", event.uploadId)
        assertEquals("p-1", event.parentId)
        assertEquals("report.pdf", event.fileName)
        assertEquals(
            com.plcoding.foldio.sync.domain.UploadCancellationReason.PARENT_DELETED,
            event.reason,
        )
        assertEquals("20", event.eventId)
    }

    @Test
    fun `UPLOAD_CANCELLED USER_CANCELLED parses with null parentId`() {
        val event = parse(
            """
            {
              "eventId": 21,
              "eventType": "UPLOAD_CANCELLED",
              "typedPayload": {
                "_type": "UploadCancelled",
                "uploadId": "u-2",
                "parentId": null,
                "fileName": "root.bin",
                "reason": "USER_CANCELLED"
              }
            }
            """.trimIndent()
        )

        assertTrue(event is SyncEvent.UploadCancelled, "expected UploadCancelled, got $event")
        assertEquals("u-2", event.uploadId)
        assertNull(event.parentId)
        assertEquals("root.bin", event.fileName)
        assertEquals(
            com.plcoding.foldio.sync.domain.UploadCancellationReason.USER_CANCELLED,
            event.reason,
        )
    }

    @Test
    fun `UPLOAD_CANCELLED with unknown reason still cancels - defaults USER_CANCELLED`() {
        // Robustness fix: a forward-compat/unknown reason must NOT drop the
        // event — the dispatcher stops the local Worker regardless of reason,
        // so an unknown value defaults to USER_CANCELLED rather than Unknown.
        val event = parse(
            """
            {
              "eventId": 22,
              "eventType": "UPLOAD_CANCELLED",
              "typedPayload": {
                "uploadId": "u-3",
                "parentId": null,
                "fileName": "x.bin",
                "reason": "SESSION_EXPIRED"
              }
            }
            """.trimIndent()
        )

        assertTrue(event is SyncEvent.UploadCancelled, "expected UploadCancelled, got $event")
        assertEquals("u-3", event.uploadId)
        assertEquals(UploadCancellationReason.USER_CANCELLED, event.reason)
    }

    @Test
    fun `UPLOAD_CANCELLED resolves uploadId from top-level itemId when payload absent`() {
        // No typedPayload / payload — uploadId must fall back to itemId so the
        // local Worker is still stopped (cross-device cancel).
        val event = parse(
            """
            {
              "eventId": 23,
              "eventType": "UPLOAD_CANCELLED",
              "itemId": "u-itemid-only"
            }
            """.trimIndent()
        )

        assertTrue(event is SyncEvent.UploadCancelled, "expected UploadCancelled, got $event")
        assertEquals("u-itemid-only", event.uploadId)
        assertEquals(UploadCancellationReason.USER_CANCELLED, event.reason)
        assertNull(event.fileName)
    }

    @Test
    fun `UPLOAD_CANCELLED with missing fileName still cancels`() {
        // fileName omitted by the server — must not throw / fold to Unknown
        // (it is unused by the handler).
        val event = parse(
            """
            {
              "eventId": 24,
              "eventType": "UPLOAD_CANCELLED",
              "typedPayload": {
                "uploadId": "u-4",
                "reason": "PARENT_DELETED"
              }
            }
            """.trimIndent()
        )

        assertTrue(event is SyncEvent.UploadCancelled, "expected UploadCancelled, got $event")
        assertEquals("u-4", event.uploadId)
        assertEquals(UploadCancellationReason.PARENT_DELETED, event.reason)
        assertNull(event.fileName)
    }

    @Test
    fun `UPLOAD_CANCELLED with no uploadId anywhere folds to Unknown`() {
        val event = parse(
            """
            {
              "eventId": 25,
              "eventType": "UPLOAD_CANCELLED",
              "typedPayload": { "reason": "USER_CANCELLED" }
            }
            """.trimIndent()
        )

        assertTrue(event is SyncEvent.Unknown, "expected Unknown, got $event")
    }

    // endregion

    @Test
    fun `UPLOAD_PROGRESS still parses from legacy payload when typedPayload is null`() {
        val event = parse(
            """
            {
              "eventId": 6,
              "eventType": "UPLOAD_PROGRESS",
              "payload": "{\"uploadId\":\"up-1\",\"chunkIndex\":4,\"totalChunks\":10,\"fileName\":\"a.pdf\"}",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.UploadProgress)
        assertEquals("up-1", event.uploadId)
        assertEquals(50, event.progress)
    }

    @Test
    fun `OPERATION_PROGRESS still parses from legacy payload when typedPayload is null`() {
        val event = parse(
            """
            {
              "eventId": 7,
              "eventType": "OPERATION_PROGRESS",
              "operationId": "op-1",
              "payload": "{\"processed\":3,\"failed\":0,\"total\":10,\"operationType\":\"MOVE\"}",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.OperationProgress)
        assertEquals("op-1", event.operationId)
        assertEquals(30, event.progress)
    }

    @Test
    fun `OPERATION_COMPLETED still parses when typedPayload is null`() {
        val event = parse(
            """{"eventId":8,"eventType":"OPERATION_COMPLETED","operationId":"op-2","typedPayload":null}"""
        )
        assertTrue(event is SyncEvent.OperationCompleted)
        assertEquals("op-2", event.operationId)
    }

    // AC-DEK-SSE-001 — COPY operationType parses cleanly through the three OPERATION_* events.
    @Test
    fun `OPERATION_PROGRESS with COPY operationType maps to OperationProgress not Unknown`() {
        val event = parse(
            """
            {
              "eventId": 70,
              "eventType": "OPERATION_PROGRESS",
              "operationId": "op-copy-1",
              "payload": "{\"processed\":5,\"failed\":0,\"total\":10,\"operationType\":\"COPY\"}",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.OperationProgress)
        assertEquals("op-copy-1", event.operationId)
        assertEquals(50, event.progress)
    }

    @Test
    fun `OPERATION_FAILED still parses when typedPayload is null`() {
        val event = parse(
            """
            {
              "eventId": 9,
              "eventType": "OPERATION_FAILED",
              "operationId": "op-3",
              "reason": "PRECONDITION",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.OperationFailed)
        assertEquals("op-3", event.operationId)
        assertEquals("PRECONDITION", event.reason)
    }

    // endregion

    // region ITEM_OPERATION_FAILED (UPG-R4-004 / -005) ----------------------------

    @Test
    fun `ITEM_OPERATION_FAILED maps to ItemOperationFailed with errorCode from payload`() {
        val event = parse(
            """
            {
              "eventId": 99,
              "eventType": "ITEM_OPERATION_FAILED",
              "itemId": "uuid-item",
              "operationId": "uuid-op",
              "payload": "{\"errorCode\":\"FILE_VERSION_CONFLICT\",\"name\":\"Q3-report.pdf\"}",
              "typedPayload": null,
              "timestamp": "2026-05-12T10:00:00Z"
            }
            """.trimIndent()
        )

        assertTrue(event is SyncEvent.ItemOperationFailed, "expected ItemOperationFailed, got $event")
        assertEquals("uuid-item", event.itemId)
        assertEquals("uuid-op", event.operationId)
        assertEquals("FILE_VERSION_CONFLICT", event.errorCode)
        assertEquals("99", event.eventId)
    }

    @Test
    fun `ITEM_OPERATION_FAILED accepts unknown errorCode without crashing`() {
        // UPG-R4-004: errorCode is a raw String, not an enum — future server codes
        // beyond the 6 documented values must not crash the client.
        val event = parse(
            """
            {
              "eventId": 100,
              "eventType": "ITEM_OPERATION_FAILED",
              "itemId": "uuid-item",
              "operationId": "uuid-op",
              "payload": "{\"errorCode\":\"FILE_NEW_FUTURE_CODE\",\"name\":\"x.pdf\"}",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.ItemOperationFailed)
        assertEquals("FILE_NEW_FUTURE_CODE", event.errorCode)
    }

    // AC-DEK-SSE-002 — FILE_QUOTA_EXCEEDED on a per-item failure round-trips cleanly.
    @Test
    fun `ITEM_OPERATION_FAILED with FILE_QUOTA_EXCEEDED errorCode round-trips`() {
        val event = parse(
            """
            {
              "eventId": 102,
              "eventType": "ITEM_OPERATION_FAILED",
              "itemId": "uuid-item",
              "operationId": "uuid-op-copy",
              "payload": "{\"errorCode\":\"FILE_QUOTA_EXCEEDED\",\"name\":\"big.bin\"}",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.ItemOperationFailed)
        assertEquals("FILE_QUOTA_EXCEEDED", event.errorCode)
    }

    @Test
    fun `ITEM_OPERATION_FAILED with null itemId falls back to Unknown`() {
        val event = parse(
            """
            {
              "eventId": 101,
              "eventType": "ITEM_OPERATION_FAILED",
              "itemId": null,
              "operationId": "uuid-op",
              "payload": "{\"errorCode\":\"GENERIC\"}",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.Unknown)
    }

    @Test
    fun `ITEM_OPERATION_FAILED with null operationId falls back to Unknown`() {
        val event = parse(
            """
            {
              "eventId": 102,
              "eventType": "ITEM_OPERATION_FAILED",
              "itemId": "uuid-item",
              "operationId": null,
              "payload": "{\"errorCode\":\"GENERIC\"}",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.Unknown)
    }

    // endregion

    // region FILE_VERSION_CONFLICT_DETECTED (UPG-R4-008 / -009) -------------------

    @Test
    fun `FILE_VERSION_CONFLICT_DETECTED parses from typedPayload preferred`() {
        val event = parse(
            """
            {
              "eventId": 200,
              "eventType": "FILE_VERSION_CONFLICT_DETECTED",
              "itemId": "uuid-file",
              "operationId": null,
              "payload": "{\"_type\":\"ConflictDetected\",\"fileId\":\"uuid-file\",\"mine\":{\"versionId\":null,\"deviceName\":\"iPhone 15\",\"modifiedAt\":\"2026-05-12T10:00:00Z\",\"sizeBytes\":52428872},\"theirs\":{\"versionId\":\"uuid-v2\",\"deviceName\":\"MacBook\",\"modifiedAt\":\"2026-05-12T10:01:00Z\",\"sizeBytes\":52428872}}",
              "typedPayload": {
                "_type": "ConflictDetected",
                "fileId": "uuid-file",
                "mine": { "versionId": null, "deviceName": "iPhone 15", "modifiedAt": "2026-05-12T10:00:00Z", "sizeBytes": 52428872 },
                "theirs": { "versionId": "uuid-v2", "deviceName": "MacBook", "modifiedAt": "2026-05-12T10:01:00Z", "sizeBytes": 52428872 }
              },
              "timestamp": "2026-05-12T10:01:00Z"
            }
            """.trimIndent()
        )

        assertTrue(event is SyncEvent.FileVersionConflictDetected, "expected FileVersionConflictDetected, got $event")
        assertEquals("uuid-file", event.fileId)
        assertNull(event.mineVersionId, "mineVersionId is null for initiate-time conflicts")
        assertEquals("iPhone 15", event.mineDeviceName)
        assertEquals("2026-05-12T10:00:00Z", event.mineModifiedAt)
        assertEquals(52428872L, event.mineSizeBytes)
        assertEquals("uuid-v2", event.theirsVersionId)
        assertEquals("MacBook", event.theirsDeviceName)
        assertEquals("2026-05-12T10:01:00Z", event.theirsModifiedAt)
        assertEquals(52428872L, event.theirsSizeBytes)
        assertEquals("200", event.eventId)
    }

    @Test
    fun `FILE_VERSION_CONFLICT_DETECTED falls back to legacy payload when typedPayload is null`() {
        // Backward-compat for the alias window: server might send only `payload`.
        val event = parse(
            """
            {
              "eventId": 201,
              "eventType": "FILE_VERSION_CONFLICT_DETECTED",
              "itemId": "uuid-file",
              "payload": "{\"_type\":\"ConflictDetected\",\"fileId\":\"uuid-file\",\"theirs\":{\"versionId\":\"v-7\",\"deviceName\":\"Laptop\",\"modifiedAt\":\"2026-05-12T11:00:00Z\",\"sizeBytes\":1024}}",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.FileVersionConflictDetected, "expected fallback path to produce named event, got $event")
        assertEquals("uuid-file", event.fileId)
        assertEquals("v-7", event.theirsVersionId)
        assertNull(event.mineVersionId)
        assertNull(event.mineDeviceName)
    }

    @Test
    fun `FILE_VERSION_CONFLICT_DETECTED with both payloads null falls back to Unknown`() {
        val event = parse(
            """
            {
              "eventId": 202,
              "eventType": "FILE_VERSION_CONFLICT_DETECTED",
              "itemId": "uuid-file",
              "payload": null,
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.Unknown)
    }

    // endregion

    // region FILE_VERSION_CONFLICT_RESOLVED (UPG-R4-012 / -013) -------------------

    @Test
    fun `FILE_VERSION_CONFLICT_RESOLVED maps KEEP_MINE with null keepBothState and newFileId`() {
        val event = parse(
            """
            {
              "eventId": 300,
              "eventType": "FILE_VERSION_CONFLICT_RESOLVED",
              "itemId": "uuid-file",
              "typedPayload": {
                "_type": "ConflictResolved",
                "fileId": "uuid-file",
                "kind": "KEEP_MINE",
                "keepBothState": null,
                "newFileId": null
              }
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.FileVersionConflictResolved)
        assertEquals("uuid-file", event.fileId)
        assertEquals(ConflictKind.KeepMine, event.kind)
    }

    @Test
    fun `FILE_VERSION_CONFLICT_RESOLVED maps KEEP_THEIRS`() {
        val event = parse(
            """
            {
              "eventId": 301,
              "eventType": "FILE_VERSION_CONFLICT_RESOLVED",
              "itemId": "uuid-file",
              "typedPayload": {
                "_type": "ConflictResolved",
                "fileId": "uuid-file",
                "kind": "KEEP_THEIRS",
                "keepBothState": null,
                "newFileId": null
              }
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.FileVersionConflictResolved)
        assertEquals(ConflictKind.KeepTheirs, event.kind)
    }

    @Test
    fun `FILE_VERSION_CONFLICT_RESOLVED maps KEEP_BOTH PENDING then FINALIZED`() {
        val pending = parse(
            """
            {
              "eventId": 302,
              "eventType": "FILE_VERSION_CONFLICT_RESOLVED",
              "itemId": "uuid-file",
              "typedPayload": {
                "_type": "ConflictResolved",
                "fileId": "uuid-file",
                "kind": "KEEP_BOTH",
                "keepBothState": "PENDING",
                "newFileId": null
              }
            }
            """.trimIndent()
        )
        assertTrue(pending is SyncEvent.FileVersionConflictResolved)
        assertEquals(ConflictKind.KeepBoth.Pending, pending.kind)

        val finalized = parse(
            """
            {
              "eventId": 303,
              "eventType": "FILE_VERSION_CONFLICT_RESOLVED",
              "itemId": "uuid-file",
              "typedPayload": {
                "_type": "ConflictResolved",
                "fileId": "uuid-file",
                "kind": "KEEP_BOTH",
                "keepBothState": "FINALIZED",
                "newFileId": "uuid-new-file"
              }
            }
            """.trimIndent()
        )
        assertTrue(finalized is SyncEvent.FileVersionConflictResolved)
        assertEquals(
            ConflictKind.KeepBoth.Finalized(newFileId = "uuid-new-file"),
            finalized.kind,
        )
    }

    @Test
    fun `FILE_VERSION_CONFLICT_RESOLVED falls back to legacy payload when typedPayload is null`() {
        val event = parse(
            """
            {
              "eventId": 304,
              "eventType": "FILE_VERSION_CONFLICT_RESOLVED",
              "itemId": "uuid-file",
              "payload": "{\"_type\":\"ConflictResolved\",\"fileId\":\"uuid-file\",\"kind\":\"KEEP_MINE\"}",
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.FileVersionConflictResolved)
        assertEquals("uuid-file", event.fileId)
        assertEquals(ConflictKind.KeepMine, event.kind)
    }

    @Test
    fun `FILE_VERSION_CONFLICT_RESOLVED with both payloads null falls back to Unknown`() {
        val event = parse(
            """
            {
              "eventId": 305,
              "eventType": "FILE_VERSION_CONFLICT_RESOLVED",
              "itemId": "uuid-file",
              "payload": null,
              "typedPayload": null
            }
            """.trimIndent()
        )
        assertTrue(event is SyncEvent.Unknown)
    }

    // endregion

    // region Unknown safety valve (UPG-R4-026) ------------------------------------

    @Test
    fun `unknown eventType maps to Unknown even after R4 additions`() {
        val event = parse(
            """{"eventId":999,"eventType":"FUTURE_UNKNOWN_TYPE","typedPayload":null}"""
        )
        if (event !is SyncEvent.Unknown) fail("expected Unknown for unrecognized eventType, got $event")
        assertEquals("FUTURE_UNKNOWN_TYPE", event.raw)
        assertEquals("999", event.eventId)
    }

    // endregion
}
