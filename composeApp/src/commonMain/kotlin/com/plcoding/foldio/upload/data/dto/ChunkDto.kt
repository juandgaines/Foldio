package com.plcoding.foldio.upload.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body of `PUT /uploads/{id}/chunks/{index}` per
 * `docs/backend-api/04-upload-flow.md`.
 *
 * `nextExpectedChunk` lets the client validate its own indexing locally;
 * `lastSuccessfulChunk` is the resume cursor used by `GET /uploads/{id}/status`.
 */
@Serializable
internal data class ChunkDto(
    val chunkIndex: Int,
    val nextExpectedChunk: Int,
    val lastSuccessfulChunk: Int,
)
