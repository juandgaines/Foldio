package com.plcoding.foldio.core.database.offline

import androidx.room.Embedded
import androidx.room.Relation
import com.plcoding.foldio.downloads.data.database.DownloadEntity
import com.plcoding.foldio.filemanagement.data.database.ItemEntity

/**
 * Typed item⨯download relation — a [DownloadEntity] joined to the [ItemEntity]
 * it pins (`downloads.fileId` → `items.id`).
 *
 * Lives in `core/database` because that is where [com.plcoding.foldio.core.database.FoldioDatabase]
 * registers BOTH entities, so the cross-entity link is declared once, centrally,
 * and validated by Room at COMPILE TIME: rename `ItemEntity.id` or
 * `DownloadEntity.fileId` and this `@Relation` fails to build rather than
 * breaking silently at runtime. (Supersedes the ad-hoc string JOIN.)
 *
 * [item] is nullable: the download row is the source of truth for "available
 * offline", but the item's cached metadata row may have been evicted (Paging)
 * while the pin survives — callers drop those.
 */
data class OfflineAvailableItem(
    @Embedded val download: DownloadEntity,
    @Relation(parentColumn = "fileId", entityColumn = "id")
    val item: ItemEntity?,
)
