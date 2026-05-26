package com.plcoding.foldio.core.domain.util

import com.plcoding.foldio.upload.domain.UploadRunningProgress

/**
 * Formats a byte count into a short human-readable string for transfer rows
 * and file metadata (e.g. `"2.1 MB"`, `"84 MB"`, `"5.2 GB"`).
 *
 * Pure Kotlin, KMP-safe (no `java.text`), so it can run in `commonMain`
 * domain/data code without dragging in a platform formatter. Returns `"—"`
 * for a `null` size — a producer that hasn't resolved the upload's byte
 * count yet (see [com.plcoding.foldio.upload.domain.UploadRunningProgress]).
 *
 * Binary units (1 KB = 1024 B). One decimal place from MB upward; whole
 * units below MB to keep the row compact.
 */
fun formatFileSize(bytes: Long?): String {
    if (bytes == null) return "—"
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024 -> "${safe / 1024L} KB"
        safe < 1024L * 1024 * 1024 -> {
            val mb = safe / (1024.0 * 1024.0)
            "${(mb * 10).toLong() / 10.0} MB"
        }
        else -> {
            val gb = safe / (1024.0 * 1024.0 * 1024.0)
            "${(gb * 10).toLong() / 10.0} GB"
        }
    }
}
