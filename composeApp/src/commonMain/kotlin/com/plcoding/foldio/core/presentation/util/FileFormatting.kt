package com.plcoding.foldio.core.presentation.util

/**
 * Stateless byte-count formatter used by presentation code across features
 * (`sync`, `versioning`, `filemanagement`, `downloads`, `home`). Pure
 * Kotlin, KMP-safe (no `java.text`) so it can also be called from data /
 * domain code that needs to surface a user-facing size on a log line or
 * notification body.
 *
 * Returns `"—"` for a `null` size — a producer that hasn't resolved the
 * upload's byte count yet (see
 * [com.plcoding.foldio.upload.domain.UploadRunningProgress]).
 *
 * Binary units (1 KB = 1024 B). One decimal place from MB upward; whole
 * units below MB to keep the row compact.
 *
 * Lives in `core/presentation/util` (not `core/domain/util` or a feature
 * `presentation/util` package) so a feature ViewModel can call it without
 * importing a sibling feature's util package (external-review #157
 * finding — the prior location at
 * `filemanagement/presentation/util/FileFormatting.kt` forced versioning
 * to import a filemanagement-presentation peer). The feature-specific
 * `formatFileMetadata(Item)` helper stays in
 * `filemanagement/presentation/util/FileFormatting.kt` because it depends
 * on the filemanagement domain model.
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
