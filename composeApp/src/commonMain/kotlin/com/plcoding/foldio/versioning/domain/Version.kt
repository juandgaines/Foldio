package com.plcoding.foldio.versioning.domain

import kotlin.time.Instant

/**
 * Canonical domain shape for a single file version. Mirrors `FileVersionDto`
 * from `docs/backend-api/06-versions.md`; the data layer maps the DTO at the
 * repository boundary so consumers never see wire types.
 *
 * The version list endpoint returns rows DESC by [versionNumber] per the spec.
 *
 * Field notes:
 *  - [id] — server-assigned UUID, primary key for Room caching.
 *  - [sizeBytes] — **encrypted-envelope** byte count on S3. NOT the value you
 *    show in the row; use [plaintextSize] for that.
 *  - [plaintextSize] — cleartext byte count (spec 011) — the value rendered in
 *    the version row size column and used to compute Range offsets for the
 *    decrypt-on-access download path.
 *  - [chunkSize] / [chunkCount] — plaintext chunk parameters used to derive
 *    Range fetch offsets for past-version preview decryption.
 *  - [deviceName] — device that uploaded this version. Nullable per the DTO;
 *    presentation renders a fallback string when null (AC-005-005, ERR-001).
 *  - [isCurrent] — true for exactly one row in the list at any time.
 *  - [isPinned] — pinned versions are protected from bulk cleanup
 *    (AC-005-021).
 *  - [createdAt] — upload timestamp; the list order is DESC by version number,
 *    which is monotonic with createdAt.
 */
data class Version(
    val id: String,
    val fileId: String,
    val versionNumber: Int,
    val sizeBytes: Long,
    val plaintextSize: Long,
    val chunkSize: Int,
    val chunkCount: Int,
    val createdAt: Instant,
    val deviceName: String?,
    val isPinned: Boolean,
    val isCurrent: Boolean,
)
