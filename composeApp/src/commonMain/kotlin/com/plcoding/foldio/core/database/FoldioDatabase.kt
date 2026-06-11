package com.plcoding.foldio.core.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import com.plcoding.foldio.conflicts.data.database.ConflictDao
import com.plcoding.foldio.conflicts.data.database.ConflictEntity
import com.plcoding.foldio.core.database.offline.OfflineFilesDao
import com.plcoding.foldio.core.database.pagination.RemoteKeysDao
import com.plcoding.foldio.core.database.pagination.RemoteKeysEntity
import com.plcoding.foldio.downloads.data.database.DownloadDao
import com.plcoding.foldio.downloads.data.database.DownloadEntity
import com.plcoding.foldio.downloads.data.database.RefreshBudgetDao
import com.plcoding.foldio.downloads.data.database.RefreshBudgetEntity
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeEntity
import com.plcoding.foldio.filemanagement.data.database.ItemDao
import com.plcoding.foldio.filemanagement.data.database.ItemEntity
import com.plcoding.foldio.filemanagement.data.database.RecentSearchEntity
import com.plcoding.foldio.filemanagement.data.database.RecentSearchesDao
import com.plcoding.foldio.upload.data.database.PendingUploadDao
import com.plcoding.foldio.upload.data.database.PendingUploadEntity
import com.plcoding.foldio.versioning.data.database.VersionDao
import com.plcoding.foldio.versioning.data.database.VersionEntity

@Database(
    entities = [
        DbVersionEntity::class,
        RemoteKeysEntity::class,
        ItemEntity::class,
        ConflictEntity::class,
        RecentSearchEntity::class,
        PendingUploadEntity::class,
        DownloadEntity::class,
        RefreshBudgetEntity::class,
        VersionEntity::class,
        EditEnvelopeEntity::class,
    ],
    version = 15
)
@ConstructedBy(FoldioDatabaseConstructor::class)
abstract class FoldioDatabase : RoomDatabase() {
    abstract fun remoteKeysDao(): RemoteKeysDao
    abstract fun itemDao(): ItemDao
    abstract fun conflictDao(): ConflictDao
    abstract fun recentSearchesDao(): RecentSearchesDao
    abstract fun pendingUploadDao(): PendingUploadDao
    abstract fun downloadDao(): DownloadDao
    abstract fun refreshBudgetDao(): RefreshBudgetDao
    abstract fun versionDao(): VersionDao
    abstract fun editEnvelopeDao(): EditEnvelopeDao

    /** Cross-entity reads spanning items + downloads (core/database). */
    abstract fun offlineFilesDao(): OfflineFilesDao
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object FoldioDatabaseConstructor : RoomDatabaseConstructor<FoldioDatabase>
