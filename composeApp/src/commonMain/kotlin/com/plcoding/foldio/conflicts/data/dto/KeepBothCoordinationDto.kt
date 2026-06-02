package com.plcoding.foldio.conflicts.data.dto

import kotlinx.serialization.Serializable

/**
 * `200 OK` response from `POST /files/{fileId}/versions/resolve/keep-both`
 * per `docs/backend-api/10-conflict-resolution.md §KEEP_BOTH`.
 *
 * Example payload:
 * ```json
 * {
 *   "keepBothToken": "opaque-string",
 *   "sourceFileId": "uuid",
 *   "sourceVersionId": "uuid",
 *   "suggestedFileName": "report (2).pdf"
 * }
 * ```
 *
 * The client carries [keepBothToken] through to
 * `POST /uploads/initiate.keepBothToken` to authorize the re-upload as a
 * new file. The token is single-use, owner-scoped, and has a configurable
 * TTL (`foldio.conflicts.keep-both-token.ttl-hours`).
 *
 * [suggestedFileName] is the server-designated unique name for the new
 * file (`report (2).pdf` style); the client uses it as the upload
 * displayName unless the user picks a custom one.
 */
@Serializable
internal data class KeepBothCoordinationDto(
    val keepBothToken: String,
    val sourceFileId: String,
    val sourceVersionId: String,
    val suggestedFileName: String,
)
