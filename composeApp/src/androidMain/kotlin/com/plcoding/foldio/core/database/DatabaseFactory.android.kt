package com.plcoding.foldio.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

actual class DatabaseFactory(
    private val context: Context,
    private val passphraseProvider: DatabasePassphraseProvider,
) {
    actual fun create(): RoomDatabase.Builder<FoldioDatabase> {
        System.loadLibrary("sqlcipher")
        val dbFile = context.getDatabasePath(DB_NAME)
        val passphrase = passphraseProvider.getPassphrase()
        return Room.databaseBuilder<FoldioDatabase>(
            context = context.applicationContext,
            name = dbFile.absolutePath,
        ).openHelperFactory(SupportOpenHelperFactory(passphrase))
    }

    companion object {
        private const val DB_NAME = "foldio.db"
    }
}
