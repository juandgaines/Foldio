package com.plcoding.foldio.upload.domain

/**
 * R5.2d — one successfully-enqueued entry returned by
 * [UploadRepository.uploadBatch]. Pairs the generated [uploadId] with the
 * originating source's [displayName] so consumers can build per-row UI
 * state without re-aligning a returned-id list against the input source
 * list by positional index (which misaligns every row after the first
 * mid-batch failure).
 */
data class BatchUploadEntry(
    val uploadId: String,
    val displayName: String,
)
