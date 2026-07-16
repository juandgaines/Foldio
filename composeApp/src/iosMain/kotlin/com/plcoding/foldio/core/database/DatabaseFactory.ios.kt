@file:OptIn(ExperimentalForeignApi::class)

package com.plcoding.foldio.core.database

import androidx.room.Room
import androidx.room.RoomDatabase
import com.plcoding.foldio.core.data.IosAppDirectories
import kotlinx.cinterop.ExperimentalForeignApi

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
        // ADR-036: Application Support, not Documents — Documents is surfaced to Files by
        // this app's UIFileSharingEnabled, where a user tidying up could delete foldio.db
        // out from under a running BGTask.
        val dbFilePath = IosAppDirectories.appSupport() + "/$DB_NAME"
        val passphrase = passphraseProvider.getPassphrase()
        return Room.databaseBuilder<FoldioDatabase>(
            name = dbFilePath,
        ).setDriver(SqlCipherNativeDriver(passphrase = passphrase))
        // Backup exclusion is applied to the PARENT DIRECTORY by [IosAppDirectories], not
        // here. Marking the file alone (the pre-ADR-036 shape) left `-wal`/`-shm` backed up:
        // SQLite warns "if a database file is separated from its WAL file, then transactions
        // that were previously committed to the database might be lost, or the database file
        // might become corrupted" — a restored device got an orphan WAL. Marking the
        // directory covers all three atomically and doesn't race SQLite's WAL creation.
    }

    companion object {
        private const val DB_NAME = "foldio.db"
    }
}
