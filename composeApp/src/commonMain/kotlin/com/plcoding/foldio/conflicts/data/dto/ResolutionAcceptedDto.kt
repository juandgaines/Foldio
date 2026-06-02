package com.plcoding.foldio.conflicts.data.dto

import kotlinx.serialization.Serializable

/**
 * Shared `200 OK` response for both `POST /resolve/keep-mine` and
 * `POST /resolve/keep-theirs` per `docs/backend-api/10-conflict-resolution.md`.
 *
 * Example payload (KEEP_MINE):
 * ```json
 * { "kind": "KEEP_MINE", "currentVersionId": "uuid-of-version-now-current" }
 * ```
 *
 * [kind] is one of `"KEEP_MINE"` or `"KEEP_THEIRS"`. [currentVersionId] is
 * the file's current version after the resolve completes (== the supplied
 * `mineVersionId` for KEEP_MINE; unchanged for KEEP_THEIRS).
 */
@Serializable
internal data class ResolutionAcceptedDto(
    val kind: String,
    val currentVersionId: String,
)
