package com.plcoding.foldio.downloads.data.database

import com.plcoding.foldio.core.database.migrations.MIGRATION_5_6

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.plcoding.foldio.core.database.FoldioDatabase
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * REAL on-device v5 → v6 migration test (R5.4 / ADR-019).
 *
 * `MigrationFiveToSixTest` (commonTest) only pins the migration SQL against a
 * fake connection — it cannot prove the upgrade actually applies cleanly to a
 * real SQLite file or that Room's runtime schema validation accepts the result.
 * That gap is exactly what its own KDoc flagged ("a real on-device migration
 * test needs androidx.room:room-testing"). This test closes it:
 *
 *  1. Create a real v5 DB via [MigrationTestHelper] (schema 5.json), seed a row
 *     into a pre-existing table so we can prove data survives.
 *  2. Run [MIGRATION_5_6] and validate against schema 6.json — Room throws here
 *     if the migrated schema doesn't match the v6 entity definitions.
 *  3. Assert the new `downloads` table is queryable and the v5 data survived.
 *
 * Uses the framework (SupportSQLite) helper path — a plain on-device SQLite
 * file, no SQLCipher — so the test needs no Keystore passphrase: it exercises
 * the migration SQL + schema validation, not encryption.
 */
@RunWith(AndroidJUnit4::class)
class DownloadMigrationOnDeviceTest {

    private val testDbName = "migration-5-6-test.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FoldioDatabase::class.java,
        emptyList(),
    )

    @Test
    fun migrate5To6_creates_downloads_table_and_preserves_existing_data() {
        // v5 schema, real file. Seed a recent_searches row (present at v5) to
        // prove the additive migration doesn't disturb existing user data.
        helper.createDatabase(testDbName, 5).apply {
            execSQL("INSERT INTO recent_searches (query, lastUsedAt) VALUES ('budget', 100)")
            close()
        }

        // Apply v5 → v6 and validate the result against the exported 6.json.
        // runMigrationsAndValidate throws if the post-migration schema diverges.
        val db = helper.runMigrationsAndValidate(testDbName, 6, true, MIGRATION_5_6)

        // New `downloads` table exists and is queryable (an empty count, not a
        // "no such table" error).
        db.query("SELECT COUNT(*) FROM downloads").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0), "fresh downloads table should be empty")
        }

        // The v5 row survived the upgrade.
        db.query("SELECT query FROM recent_searches").use { cursor ->
            assertTrue(cursor.moveToFirst(), "the pre-existing recent_searches row must survive")
            assertEquals("budget", cursor.getString(0))
        }

        // The fileId index Room expects at v6 exists under its conventional name.
        db.query(
            "SELECT name FROM sqlite_master WHERE type='index' AND name='index_downloads_fileId'",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst(), "index_downloads_fileId must exist after migration")
        }

        db.close()
    }
}
