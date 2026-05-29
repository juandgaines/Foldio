package com.plcoding.foldio.core.presentation.util

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Stateless time-formatting helpers used by presentation code across
 * `home/`, `filemanagement/`, `versioning/`, and any future feature that
 * renders a relative timestamp or a calendar date.
 *
 * Pure KMP code (kotlinx-datetime + kotlin.time) — no platform formatters,
 * no domain types. The helpers live in `core/presentation/util` so a
 * feature ViewModel / screen can call them without importing a sibling
 * feature's util package (external-review #157 finding: a cross-feature
 * presentation peer import — see commit moving these out of
 * `filemanagement/presentation/util/FileFormatting.kt`).
 *
 * The feature-specific `formatFileMetadata(Item)` helper stays in
 * `filemanagement/presentation/util/FileFormatting.kt` because it depends
 * on the filemanagement domain model.
 */

/**
 * Calendar date in the device's current time zone, formatted as a
 * locale-neutral abbreviated label (e.g. `"May 29, 2026"`). Used by the
 * recents-screen "Earlier" section header and by [formatRelativeTime] as the
 * fall-through for anything older than yesterday.
 *
 * Locale neutrality is deliberate — we format the month name in English
 * because the rest of the file-versioning / recents UI is not yet
 * localised. When localisation lands this will swap to a `LocalDateTime`
 * formatter with a platform-aware month-name lookup.
 */
fun formatDate(instant: Instant): String {
    val local = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    val months = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )
    val month = months[local.month.ordinal]
    return "$month ${local.day}, ${local.year}"
}

/**
 * Relative timestamp suitable for a single line of UI metadata
 * (e.g. `"Just now"`, `"12 min ago"`, `"5 hrs ago"`, `"Yesterday 3:45 PM"`,
 * or [formatDate]'s output for anything older).
 *
 * `Yesterday` time-of-day is rendered in 12-hour form to avoid the
 * `"Yesterday 18:30 PM"` / `"Yesterday 00:15 AM"` artefact (PR #13).
 */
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
