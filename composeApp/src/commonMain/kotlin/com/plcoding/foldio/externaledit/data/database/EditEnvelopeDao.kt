package com.plcoding.foldio.externaledit.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Room DAO for [EditEnvelopeEntity]. Two access patterns:
 *
 *  - **Decrypt-time cache-hit lookup** — `byFileVersion(fileId, versionId)`
 *    returns the metadata + `wrappedDek` to be combined with the on-disk
 *    ciphertext. Followed immediately by [touchLastAccessed] when the
 *    decrypt succeeds.
 *
 *  - **Sweeper scan** — `allOrderedByLastAccessedAsc()`, `totalSize()`,
 *    `delete(...)` drive the TTL + adaptive-LRU eviction loop.
 *
 * No `Flow` observers — the warm cache is never surfaced to the UI (per
 * ADR-026 §1 the user shouldn't see / manage individual warm-cache
 * entries, only the bulk "Clear cache" action in Settings).
 */
@Dao
interface EditEnvelopeDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: EditEnvelopeEntity)

    @Query("SELECT * FROM edit_envelope_cache WHERE fileId = :fileId AND versionId = :versionId")
    suspend fun byFileVersion(fileId: String, versionId: String): EditEnvelopeEntity?

    /** Returns all rows ordered oldest-access first — sweeper iteration order. */
    @Query("SELECT * FROM edit_envelope_cache ORDER BY lastAccessedAt ASC")
    suspend fun allOrderedByLastAccessedAsc(): List<EditEnvelopeEntity>

    /** Sum of `byteSize` across all rows. Drives the budget gate in the sweeper. */
    @Query("SELECT COALESCE(SUM(byteSize), 0) FROM edit_envelope_cache")
    suspend fun totalSize(): Long

    /** Row count — used by min-keep-N enforcement. */
    @Query("SELECT COUNT(*) FROM edit_envelope_cache")
    suspend fun count(): Int

    @Query(
        "UPDATE edit_envelope_cache SET lastAccessedAt = :now " +
            "WHERE fileId = :fileId AND versionId = :versionId"
    )
    suspend fun touchLastAccessed(fileId: String, versionId: String, now: Long)

    @Query(
        "DELETE FROM edit_envelope_cache " +
            "WHERE fileId = :fileId AND versionId = :versionId"
    )
    suspend fun delete(fileId: String, versionId: String)

    /**
     * Drops every warm-cache row for [fileId] regardless of `versionId`.
     * Used by [com.plcoding.foldio.externaledit.data.EditEnvelopeAligner.onItemDeleted]
     * when an SSE `ITEM_DELETED` arrives — the file no longer exists
     * server-side, so every cached version of it is dead weight.
     */
    @Query("DELETE FROM edit_envelope_cache WHERE fileId = :fileId")
    suspend fun deleteByFileId(fileId: String)

    /**
     * Drops warm-cache rows for [fileId] whose versionId differs from
     * [keepVersionId]. Used by
     * [com.plcoding.foldio.externaledit.data.EditEnvelopeAligner.onItemVersionAdvanced]
     * when SSE `ITEM_VERSION_CREATED` arrives — the older versions are
     * still decryptable (the per-version DEK still works) but never
     * surfaced through Edit again because the editor always pins
     * open-time `currentVersionId`. Past-version View goes through the
     * network leg, not the warm cache, so old entries here are pure
     * dead weight.
     */
    @Query("DELETE FROM edit_envelope_cache WHERE fileId = :fileId AND versionId != :keepVersionId")
    suspend fun deleteOtherVersions(fileId: String, keepVersionId: String)

    /** Returns the versionIds of every warm-cache row for [fileId]. */
    @Query("SELECT versionId FROM edit_envelope_cache WHERE fileId = :fileId")
    suspend fun versionsForFile(fileId: String): List<String>

    /** Settings "Clear cache" — drops every row. Files on disk are wiped separately by the cache store. */
    @Query("DELETE FROM edit_envelope_cache")
    suspend fun deleteAll()
}
