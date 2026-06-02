package com.plcoding.foldio.conflicts.data.dto

import kotlinx.serialization.Serializable

/**
 * `POST /files/{fileId}/versions/resolve/keep-both` request body per
 * `docs/backend-api/10-conflict-resolution.md §KEEP_BOTH`.
 *
 * Server returns a [KeepBothCoordinationDto] containing the single-use
 * `keepBothToken` the client uses on the subsequent `POST /uploads/initiate`.
 */
@Serializable
internal data class ResolveKeepBothRequest(
    val baseVersionId: String,
    val sourceVersionId: String,
)
