package com.plcoding.foldio.core.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import com.plcoding.foldio.core.database.offline.OfflineFilesDao
import com.plcoding.foldio.core.database.pagination.RemoteKeysDao
import com.plcoding.foldio.core.database.pagination.RemoteKeysEntity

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
        ExportJobEntity::class,
        ExternalEditKeyEntity::class,
    ],
    version = 19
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
    abstract fun exportJobDao(): ExportJobDao
    abstract fun externalEditKeyDao(): ExternalEditKeyDao

    /** Cross-entity reads spanning items + downloads (core/database). */
    abstract fun offlineFilesDao(): OfflineFilesDao
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object FoldioDatabaseConstructor : RoomDatabaseConstructor<FoldioDatabase>
