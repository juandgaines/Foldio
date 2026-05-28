package com.plcoding.foldio.versioning.domain

import kotlin.time.Instant

/**
 * Canonical domain shape for a single file version.
 *
 * [FUTURE-PHASE] STUB — scaffold only; the eventual fields mirror
 * `FileVersionDto` from `docs/backend-api/06-versions.md`. Holding the
 * skeleton minimal so the pipeline run can fill in details against the
 * fresh DTO without ripping out anything that's been over-specified here.
 */
data class Version(
    val id: String,
    val fileId: String,
    val versionNumber: Int,
    val sizeBytes: Long,
    val createdAt: Instant,
    val createdByDeviceId: String?,
    val isPinned: Boolean,
    val isCurrent: Boolean,
)
