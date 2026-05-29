package com.plcoding.foldio.filemanagement.presentation.util

import com.plcoding.foldio.core.presentation.util.formatFileSize
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.FileType
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Filemanagement-specific item metadata formatter. Depends on the
 * filemanagement domain `Item` type so it stays in this package; the
 * underlying byte-count + time helpers were extracted to
 * `core/presentation/util/` (see [formatFileSize] +
 * [com.plcoding.foldio.core.presentation.util.formatRelativeTime]) so a
 * sibling feature can call them without importing this package.
 */
fun formatFileMetadata(item: Item): String {
    val dateStr = com.plcoding.foldio.core.presentation.util.formatDate(item.updatedAt)
    return if (item.type == FileType.FOLDER) {
        dateStr
    } else {
        val sizeStr = formatFileSize(item.sizeBytes)
        if (item.sizeBytes != null) "$dateStr · $sizeStr" else dateStr
    }
}

/**
 * Recents-screen time-bucket categorisation. Single-consumer (only
 * [com.plcoding.foldio.filemanagement.presentation.recents.RecentsScreen]),
 * conceptually tied to the Recents grouping, so it stays in this package.
 */
enum class RecentSection { TODAY, YESTERDAY, THIS_WEEK, EARLIER }

fun categorizeByTime(instant: Instant): RecentSection {
    val now = Clock.System.now()
    val diff = now - instant

    return when {
        diff.inWholeHours < 24 -> RecentSection.TODAY
        diff.inWholeHours < 48 -> RecentSection.YESTERDAY
        diff.inWholeDays < 7 -> RecentSection.THIS_WEEK
        else -> RecentSection.EARLIER
    }
}
