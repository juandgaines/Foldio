package com.plcoding.foldio.filemanagement.presentation.util

import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.FileType
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

fun formatFileMetadata(item: Item): String {
    val dateStr = formatDate(item.updatedAt)
    return if (item.type == FileType.FOLDER) {
        dateStr
    } else {
        val sizeStr = item.sizeBytes?.let { formatFileSize(it) }
        if (sizeStr != null) "$dateStr \u00B7 $sizeStr" else dateStr
    }
}

fun formatFileSize(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        bytes < 1024L * 1024 * 1024 -> {
            val mb = bytes / (1024.0 * 1024.0)
            "${(mb * 10).toLong() / 10.0} MB"
        }
        else -> {
            val gb = bytes / (1024.0 * 1024.0 * 1024.0)
            "${(gb * 10).toLong() / 10.0} GB"
        }
    }
}

fun formatDate(instant: Instant): String {
    val local = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    val months = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )
    val month = months[local.month.ordinal]
    return "$month ${local.day}, ${local.year}"
}

fun formatRelativeTime(instant: Instant): String {
    val now = Clock.System.now()
    val diff = now - instant

    return when {
        diff.inWholeMinutes < 1 -> "Just now"
        diff.inWholeMinutes < 60 -> "${diff.inWholeMinutes} min ago"
        diff.inWholeHours < 24 -> "${diff.inWholeHours} hrs ago"
        diff.inWholeHours < 48 -> {
            val local = instant.toLocalDateTime(TimeZone.currentSystemDefault())
            // Convert 24-hour to 12-hour. Without this, "Yesterday 18:30 PM"
            // and "Yesterday 00:15 AM" would render as-is (flagged in PR #13).
            val hour12 = when {
                local.hour == 0 -> 12
                local.hour > 12 -> local.hour - 12
                else -> local.hour
            }
            val suffix = if (local.hour < 12) "AM" else "PM"
            val minute = local.minute.toString().padStart(2, '0')
            "Yesterday $hour12:$minute $suffix"
        }
        else -> formatDate(instant)
    }
}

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
