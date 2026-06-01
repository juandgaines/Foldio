package com.plcoding.foldio.versioning.data

import com.plcoding.foldio.versioning.data.database.VersionEntity
import com.plcoding.foldio.versioning.data.dto.FileVersionDto
import com.plcoding.foldio.versioning.data.dto.VersionDownloadUrlDto
import com.plcoding.foldio.versioning.data.dto.toDomain
import com.plcoding.foldio.versioning.data.dto.toEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * Mapper round-trip + boundary parsing tests for the versioning data layer.
 *
 * Pins:
 *  - `FileVersionDto → Version` (toDomain) preserves every wire field,
 *    parses ISO-8601 `createdAt` into a `kotlin.time.Instant`, and forwards
 *    the boolean flags untouched.
 *  - `FileVersionDto → VersionEntity` (toEntity) serialises the same Instant
 *    to epoch millis so the Room column stays a primitive Long.
 *  - `VersionEntity → Version` (toDomain) reconstitutes the Instant from epoch
 *    millis (DTO → Entity → Domain is lossless for whole-millisecond
 *    timestamps).
 *  - `VersionDownloadUrlDto → DownloadUrlInfo` parses the 15-minute TTL
 *    timestamp into an Instant.
 */
class VersionMappersTest {

    @Test
    fun `FileVersionDto toDomain preserves every field and parses ISO-8601 createdAt`() {
        val dto = sampleDto()

        val domain = dto.toDomain(fileId = "file-1")

        assertEquals("v-7", domain.id)
        assertEquals("file-1", domain.fileId)
        assertEquals(7, domain.versionNumber)
        assertEquals(2_048L, domain.sizeBytes)
        assertEquals(1_024L, domain.plaintextSize)
        assertEquals(64 * 1024, domain.chunkSize)
        assertEquals(16, domain.chunkCount)
        assertEquals("MacBook Pro", domain.deviceName)
        assertEquals(true, domain.isPinned)
        assertEquals(false, domain.isCurrent)
        assertEquals(Instant.parse("2026-05-12T10:01:00Z"), domain.createdAt)
    }

    @Test
    fun `FileVersionDto toDomain forwards a null deviceName`() {
        val domain = sampleDto(deviceName = null).toDomain(fileId = "file-1")

        assertEquals(null, domain.deviceName)
    }

    @Test
    fun `FileVersionDto toEntity serialises createdAt to epoch millis`() {
        val dto = sampleDto(createdAt = "2026-05-12T10:01:00Z")

        val entity = dto.toEntity(fileId = "file-1")

        assertEquals(
            Instant.parse("2026-05-12T10:01:00Z").toEpochMilliseconds(),
            entity.createdAt,
        )
        assertEquals("v-7", entity.versionId)
        assertEquals("file-1", entity.fileId)
        assertEquals(7, entity.versionNumber)
        assertEquals(2_048L, entity.sizeBytes)
        assertEquals(1_024L, entity.plaintextSize)
        assertEquals(64 * 1024, entity.chunkSize)
        assertEquals(16, entity.chunkCount)
        assertEquals("MacBook Pro", entity.deviceName)
        assertEquals(true, entity.isPinned)
        assertEquals(false, entity.isCurrent)
    }

    @Test
    fun `VersionEntity toDomain reconstitutes createdAt from epoch millis`() {
        val entity = sampleEntity(
            createdAt = Instant.parse("2026-05-12T10:01:00Z").toEpochMilliseconds(),
        )

        val domain = entity.toDomain()

        assertEquals(Instant.parse("2026-05-12T10:01:00Z"), domain.createdAt)
        assertEquals("v-7", domain.id)
        assertEquals("file-1", domain.fileId)
        assertEquals(true, domain.isPinned)
        assertEquals(false, domain.isCurrent)
    }

    @Test
    fun `DTO -- Entity -- Domain round-trip is lossless`() {
        val original = sampleDto()
        val entity = original.toEntity(fileId = "file-1")
        val viaEntity = entity.toDomain()
        val direct = original.toDomain(fileId = "file-1")

        // Going DTO → Entity → Domain produces the same Version as DTO →
        // Domain (whole-millisecond timestamps survive the long-trip).
        assertEquals(direct, viaEntity)
    }

    @Test
    fun `pinned flag is preserved across both mapping paths`() {
        val pinnedDto = sampleDto(isPinned = true, isCurrent = false)
        assertEquals(true, pinnedDto.toDomain("file-1").isPinned)
        assertEquals(true, pinnedDto.toEntity("file-1").isPinned)
        assertEquals(true, pinnedDto.toEntity("file-1").toDomain().isPinned)

        val unpinnedDto = sampleDto(isPinned = false, isCurrent = true)
        assertEquals(false, unpinnedDto.toDomain("file-1").isPinned)
        assertEquals(true, unpinnedDto.toDomain("file-1").isCurrent)
    }

    @Test
    fun `VersionDownloadUrlDto toDomain parses ISO-8601 expiresAt`() {
        val dto = VersionDownloadUrlDto(
            signedUrl = "https://s3.test/blob?sig=abc",
            expiresAt = "2026-05-12T10:16:00Z",
            wrappedDek = "QUJDRA==",
            chunkSize = 64 * 1024,
            chunkCount = 1,
        )

        val domain = dto.toDomain()

        assertEquals("https://s3.test/blob?sig=abc", domain.url)
        assertEquals(Instant.parse("2026-05-12T10:16:00Z"), domain.expiresAt)
    }

    // region helpers ----------------------------------------------------------

    private fun sampleDto(
        versionId: String = "v-7",
        versionNumber: Int = 7,
        sizeBytes: Long = 2_048L,
        deviceName: String? = "MacBook Pro",
        isPinned: Boolean = true,
        isCurrent: Boolean = false,
        createdAt: String = "2026-05-12T10:01:00Z",
        plaintextSize: Long = 1_024L,
        chunkSize: Int = 64 * 1024,
        chunkCount: Int = 16,
        wrappedDek: String = "QUJDRA==",
    ): FileVersionDto = FileVersionDto(
        versionId = versionId,
        versionNumber = versionNumber,
        sizeBytes = sizeBytes,
        deviceName = deviceName,
        isPinned = isPinned,
        isCurrent = isCurrent,
        createdAt = createdAt,
        plaintextSize = plaintextSize,
        chunkSize = chunkSize,
        chunkCount = chunkCount,
        wrappedDek = wrappedDek,
    )

    private fun sampleEntity(
        versionId: String = "v-7",
        fileId: String = "file-1",
        versionNumber: Int = 7,
        sizeBytes: Long = 2_048L,
        plaintextSize: Long = 1_024L,
        chunkSize: Int = 64 * 1024,
        chunkCount: Int = 16,
        createdAt: Long = 0L,
        deviceName: String? = "MacBook Pro",
        isPinned: Boolean = true,
        isCurrent: Boolean = false,
        wrappedDek: String? = "QUJDRA==",
    ): VersionEntity = VersionEntity(
        versionId = versionId,
        fileId = fileId,
        versionNumber = versionNumber,
        sizeBytes = sizeBytes,
        plaintextSize = plaintextSize,
        chunkSize = chunkSize,
        chunkCount = chunkCount,
        createdAt = createdAt,
        deviceName = deviceName,
        isPinned = isPinned,
        isCurrent = isCurrent,
        wrappedDek = wrappedDek,
    )

    // endregion
}
