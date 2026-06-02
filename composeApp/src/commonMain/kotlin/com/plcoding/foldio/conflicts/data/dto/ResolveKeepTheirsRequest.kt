package com.plcoding.foldio.conflicts.data.dto

import kotlinx.serialization.Serializable

/**
 * `POST /files/{fileId}/versions/resolve/keep-theirs` request body per
 * `docs/backend-api/10-conflict-resolution.md §KEEP_THEIRS`.
 *
 * Validation + SSE fan-out only — no state mutation on success.
 * The client's pending version (if any) is preserved by the server's
 * durable history (Constitution §XIII).
 */
@Serializable
internal data class ResolveKeepTheirsRequest(
    val baseVersionId: String,
)
