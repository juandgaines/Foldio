package com.plcoding.foldio.core.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import com.plcoding.foldio.conflicts.data.database.ConflictDao
import com.plcoding.foldio.conflicts.data.database.ConflictEntity
import com.plcoding.foldio.core.database.pagination.RemoteKeysDao
import com.plcoding.foldio.core.database.pagination.RemoteKeysEntity
import com.plcoding.foldio.filemanagement.data.database.ItemDao
import com.plcoding.foldio.filemanagement.data.database.ItemEntity

@Database(
    entities = [
        DbVersionEntity::class,
        RemoteKeysEntity::class,
        ItemEntity::class,
        ConflictEntity::class,
    ],
    version = 2
)
@ConstructedBy(FoldioDatabaseConstructor::class)
abstract class FoldioDatabase : RoomDatabase() {
    abstract fun remoteKeysDao(): RemoteKeysDao
    abstract fun itemDao(): ItemDao
    abstract fun conflictDao(): ConflictDao
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object FoldioDatabaseConstructor : RoomDatabaseConstructor<FoldioDatabase>
