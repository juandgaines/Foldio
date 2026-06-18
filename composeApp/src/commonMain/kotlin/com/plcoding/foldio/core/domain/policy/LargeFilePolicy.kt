package com.plcoding.foldio.core.domain.policy

/**
 * Cross-feature size policy for "fetch the bytes now vs. confirm a download
 * first" decisions. Lives in core so every feature (filemanagement, versioning,
 * home) shares one threshold without depending on each other.
 */
object LargeFilePolicy {
    /**
     * A not-yet-downloaded file larger than this pulls its bytes into the warm
     * cache on open; above it we confirm the download first (15 MiB).
     */
    const val LARGE_THRESHOLD_BYTES = 15L * 1024 * 1024
}
