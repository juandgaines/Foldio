package com.plcoding.foldio.core.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import com.plcoding.foldio.core.database.pagination.RemoteKeysDao
import com.plcoding.foldio.core.database.pagination.RemoteKeysEntity

@Database(
    entities = [
        DbVersionEntity::class,
        RemoteKeysEntity::class
    ],
    version = 1
)
@ConstructedBy(FoldioDatabaseConstructor::class)
abstract class FoldioDatabase : RoomDatabase() {
    abstract fun remoteKeysDao(): RemoteKeysDao
}

@Suppress("NO_ACTUAL_FOR_EXPECT")
expect object FoldioDatabaseConstructor : RoomDatabaseConstructor<FoldioDatabase>
