package com.plcoding.foldio.core.database

import androidx.room.RoomDatabase

/**
 * Platform-specific factory for creating the Room database builder.
 *
 * Android uses [android.content.Context] to resolve the database path.
 * iOS uses [NSFileManager] to resolve the documents directory.
 *
 * The returned [RoomDatabase.Builder] can be further configured with
 * migrations, callbacks, and SQLCipher encryption before calling [RoomDatabase.Builder.build].
 */
expect class DatabaseFactory {
    fun create(): RoomDatabase.Builder<FoldioDatabase>
}
