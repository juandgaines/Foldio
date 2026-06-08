package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.database.ConflictEntity
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRecord.Detection
import com.plcoding.foldio.core.domain.DevicePlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Locks down the EXT-014 `minePlatform` round-trip + the lenient parse
 * fallback for unrecognized future enum values.
 *
 * Domain ↔ entity mapping invariants this test pins:
 *  - D1 (EditEdit) with a non-null backend `mineDeviceName` and a null
 *    `minePlatform` round-trips with both fields preserved.
 *  - D2 (DeletedElsewhere) with a non-null `minePlatform` and null
 *    `mineDeviceName` round-trips with the enum stored as `.name` and
 *    rehydrated to the right variant.
 *  - A persisted `minePlatform` value the current build doesn't recognize
 *    resolves to `DevicePlatform.UNKNOWN` instead of crashing — the
 *    forward-compat contract of `valueOfOrUnknown`.
 *  - A NULL persisted `minePlatform` column resolves to `null` on the
 *    domain side (= D1 row semantics — VM falls through to mineDeviceName).
 */
class ConflictEntityMapperTest {

    @Test
    fun `D1 record round-trips with backend deviceName and null platform`() {
        val original = ConflictRecord(
            fileId = "f-d1",
            mineVersionId = "v-mine",
            detection = Detection.EditEdit(theirsVersionId = "v-theirs"),
            kind = null,
            status = ConflictRecord.STATUS_DETECTED,
            detectedAt = "2026-06-03T00:00:00Z",
            mineDeviceName = "iPhone 14 Pro",
            theirsDeviceName = "Pixel 7",
            mineSizeBytes = 1024L,
            theirsSizeBytes = 2048L,
            minePlatform = null,
        )

        val rehydrated = original.toEntity().toDomain()

        assertEquals(original, rehydrated)
        assertNull(rehydrated.minePlatform, "D1 row carries no structured platform")
        assertEquals("iPhone 14 Pro", rehydrated.mineDeviceName)
    }

    @Test
    fun `D2 record persists platform as enum name and rehydrates the variant`() {
        val original = ConflictRecord(
            fileId = "f-d2",
            mineVersionId = "v-base",
            detection = Detection.DeletedElsewhere,
            kind = null,
            status = ConflictRecord.STATUS_DETECTED,
            detectedAt = "2026-06-03T00:00:00Z",
            mineDeviceName = null,
            theirsDeviceName = null,
            mineSizeBytes = 4096L,
            theirsSizeBytes = null,
            minePlatform = DevicePlatform.ANDROID,
        )

        val entity = original.toEntity()
        assertEquals(
            "ANDROID", entity.minePlatform,
            "persisted form must be the enum's .name string",
        )

        val rehydrated = entity.toDomain()
        assertEquals(DevicePlatform.ANDROID, rehydrated.minePlatform)
        assertNull(rehydrated.mineDeviceName, "D2 row leaves mineDeviceName null")
    }

    @Test
    fun `unrecognized persisted platform value resolves to UNKNOWN`() {
        // Simulate a forward-compat scenario: a future build wrote a
        // platform variant ("WEB") this build hasn't shipped yet. The
        // mapper must NOT throw — it must fall back to UNKNOWN so the VM
        // can still render a generic device label.
        val entity = ConflictEntity(
            fileId = "f-future",
            mineVersionId = "v-base",
            theirsVersionId = null,
            detectionKind = ConflictRecord.DETECTION_DELETED_ELSEWHERE,
            kind = null,
            status = ConflictRecord.STATUS_DETECTED,
            detectedAt = "2026-06-03T00:00:00Z",
            mineDeviceName = null,
            theirsDeviceName = null,
            mineSizeBytes = null,
            theirsSizeBytes = null,
            minePlatform = "WEB",
        )

        val rehydrated = entity.toDomain()

        assertEquals(DevicePlatform.UNKNOWN, rehydrated.minePlatform)
    }

    @Test
    fun `null persisted platform column resolves to null on the domain side`() {
        // A pre-EXT-014 row (migrated from v10) has NULL in the new
        // column. That must stay null in the domain — the VM uses
        // nullability as the "is this a D1 wire-string row" discriminator.
        val entity = ConflictEntity(
            fileId = "f-legacy",
            mineVersionId = "v-mine",
            theirsVersionId = "v-theirs",
            detectionKind = ConflictRecord.DETECTION_EDIT_EDIT,
            kind = null,
            status = ConflictRecord.STATUS_DETECTED,
            detectedAt = "2026-06-03T00:00:00Z",
            mineDeviceName = "Pixel 7",
            theirsDeviceName = "MacBook Pro",
            mineSizeBytes = null,
            theirsSizeBytes = null,
            minePlatform = null,
        )

        val rehydrated = entity.toDomain()

        assertNull(rehydrated.minePlatform)
        assertEquals("Pixel 7", rehydrated.mineDeviceName)
    }
}
