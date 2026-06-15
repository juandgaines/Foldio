package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.database.ItemEntity
import com.plcoding.foldio.filemanagement.data.dto.ContentItemDto
import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.FileType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Covers the type-discriminator parsing contract pinned by UPG-002-006 / -007.
 *
 * Exercises `parseFileType` indirectly through the public `toDomain()`
 * mappers since the function is intentionally file-private — the DTO and
 * entity boundaries are the only places callers see resolved `FileType`.
 */
class ItemMapperTest {

    @Test
    fun `DTO with type REGULAR parses to FileType_REGULAR`() {
        val dto = sampleDto(type = "REGULAR")

        val item = dto.toDomain()

        assertEquals(FileType.REGULAR, item.type)
    }

    @Test
    fun `DTO with type FOLDER parses to FileType_FOLDER`() {
        val dto = sampleDto(type = "FOLDER")

        val item = dto.toDomain()

        assertEquals(FileType.FOLDER, item.type)
    }

    @Test
    fun `legacy DTO type FILE is read as REGULAR for back-compat`() {
        // Dual-read contract from UPG-002-007: a cached/replayed payload
        // carrying the old discriminator must not crash or fall to UNKNOWN.
        val dto = sampleDto(type = "FILE")

        val item = dto.toDomain()

        assertEquals(FileType.REGULAR, item.type)
    }

    @Test
    fun `ItemEntity with legacy FILE type reads as REGULAR until migration runs`() {
        // Pre-migration cached rows still carry "FILE" in ItemEntity.type;
        // the dual-read keeps the browser populated during the upgrade
        // window before MIGRATION_3_4 has executed.
        val entity = sampleEntity(type = "FILE")

        val item = entity.toDomain()

        assertEquals(FileType.REGULAR, item.type)
    }

    @Test
    fun `unknown type string falls back to REGULAR`() {
        // Forward-compat for future server-added values (LINK / SHORTCUT).
        // Catch-branch fallback was previously FILE — now REGULAR.
        val dto = sampleDto(type = "SHORTCUT")

        val item = dto.toDomain()

        assertEquals(FileType.REGULAR, item.type)
    }

    @Test
    fun `toEntity stores the FileKind computed from a file's mimeType`() {
        // Backs the local file-type filter: ItemEntity.kind is the persisted
        // classifier result the DAO predicate filters on.
        val entity = sampleDto(type = "REGULAR", mimeType = "image/png").toDomain().toEntity()

        assertEquals(FileKind.IMAGE.wire, entity.kind)
    }

    @Test
    fun `toEntity leaves kind null for folders`() {
        // Folders are not a FileKind, so a non-null kindFilter predicate
        // (kind = :kindFilter) naturally excludes them.
        val entity = sampleDto(type = "FOLDER", mimeType = null).toDomain().toEntity()

        assertNull(entity.kind)
    }

    @Test
    fun `toEntity classifies an unknown file mimeType as OTHER`() {
        val entity = sampleDto(type = "REGULAR", mimeType = "application/octet-stream")
            .toDomain().toEntity()

        assertEquals(FileKind.OTHER.wire, entity.kind)
    }

    private fun sampleDto(type: String, mimeType: String? = null) = ContentItemDto(
        id = "id-1",
        type = type,
        name = "thing",
        parentId = null,
        mimeType = mimeType,
        sizeBytes = null,
        currentVersionId = null,
        createdAt = "2026-05-07T10:00:00Z",
        updatedAt = "2026-05-07T10:00:00Z",
    )

    private fun sampleEntity(type: String) = ItemEntity(
        id = "id-1",
        name = "thing",
        type = type,
        parentId = null,
        mimeType = null,
        sizeBytes = null,
        currentVersionId = null,
        createdAt = 0L,
        updatedAt = 0L,
    )
}
