@file:OptIn(ExperimentalForeignApi::class)

package com.plcoding.foldio.core.database

import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

actual class DatabaseFactory {
    actual fun create(): RoomDatabase.Builder<FoldioDatabase> {
        val dbFilePath = documentDirectory() + "/$DB_NAME"
        return Room.databaseBuilder<FoldioDatabase>(
            name = dbFilePath
        )
    }

    private fun documentDirectory(): String {
        val documentDirectory = NSFileManager.defaultManager.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = false,
            error = null
        )?.path

        return requireNotNull(documentDirectory)
    }

    companion object {
        private const val DB_NAME = "foldio.db"
    }
}
