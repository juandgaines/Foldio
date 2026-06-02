package com.plcoding.foldio.conflicts.data.dto

import kotlinx.serialization.Serializable

/**
 * `POST /files/{fileId}/versions/resolve/keep-mine` request body per
 * `docs/backend-api/10-conflict-resolution.md §KEEP_MINE`.
 *
 * Compare-and-swap: server promotes [mineVersionId] iff
 * `currentVersionId == baseVersionId`.
 */
@Serializable
internal data class ResolveKeepMineRequest(
    val baseVersionId: String,
    val mineVersionId: String,
)
