@file:OptIn(ExperimentalForeignApi::class)

package com.plcoding.foldio.core.database

import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

/**
 * iOS Room database factory (Desquared primary path, Step 2.6e).
 *
 * Wires the [SqlCipherNativeDriver] into the Room builder so every
 * connection opens via `NativeSQLiteDriver` + `PRAGMA key`. The SQLCipher
 * CocoaPod (linked via `linkOnly = true`) provides the `sqlite3_*` symbols
 * the driver calls into — see ADR-004 and `SqlCipherNativeDriver` kdoc.
 *
 * Fallback path (if Step 2.6e verification fails): revert this class to the
 * plain `Room.databaseBuilder(name=...)` form and call an `applyDataProtection`
 * helper on the DB file afterwards.
 */
actual class DatabaseFactory(
    private val passphraseProvider: DatabasePassphraseProvider,
) {
    actual fun create(): RoomDatabase.Builder<FoldioDatabase> {
        val dbFilePath = documentDirectory() + "/$DB_NAME"
        val passphrase = passphraseProvider.getPassphrase()
        return Room.databaseBuilder<FoldioDatabase>(
            name = dbFilePath,
        ).setDriver(SqlCipherNativeDriver(passphrase = passphrase))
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
