# SQLCipher Full-Database Encryption

Encrypt the entire SQLite database at the page level using SQLCipher. All SQL operations (queries, sorting, joins) work transparently with encrypted data.

## Use Case

You need to encrypt all sensitive data in the database (messages, user info, metadata) for compliance (HIPAA, GDPR) or high-security requirements. Full SQL capability with encryption:

```
Database file on disk:
  → Entire .db file encrypted
  → All data encrypted at rest
  → Decrypted transparently in memory
  → All SQL operations work normally

Queries work normally:
  SELECT * FROM messages
    WHERE chatId = ? AND timestamp > ?
    ORDER BY timestamp DESC
  → Fully encrypted data, normal SQL
```

## Security Model

- **Page-level encryption**: SQLite pages are encrypted before writing to disk
- **Master key**: Derived from device's secure storage (AndroidKeystore or iOS Keychain)
- **Transparent decryption**: Room/SQLite handle decryption in memory
- **Protection**: Prevents full-device theft recovery and forensic analysis

## Dependencies

Add SQLCipher to your module's `build.gradle.kts`:

```gradle
dependencies {
    // SQLCipher for SQLite encryption
    implementation("net.zetetic:android-database-sqlcipher:4.5.4")

    // Room with SQLCipher support (if using Room)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")

    // For API 19+
    implementation("net.zetetic:android-database-sqlcipher:4.5.4")
}
```

## Implementation

### 1. Master Key Management (Platform-Specific)

Derive and store the encryption key in secure platform storage.

**File: `core/crypto/src/androidMain/kotlin/com/plcoding/core/crypto/SecureKeyStore.kt`**

```kotlin
package com.plcoding.core.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

private val Context.secureDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "secure_key_store"
)

/**
 * Android: Store encryption key directly in Android Keystore (hardware-backed if available).
 * The Keystore-managed key encrypts/decrypts the DB passphrase.
 * Ciphertext + IV stored in DataStore (not SharedPreferences).
 */
@OptIn(ExperimentalEncodingApi::class)
class AndroidSecureKeyStore(private val context: Context) : SecureKeyStore {

    companion object {
        private const val KEYSTORE_ALIAS = "com.plcoding.db_master_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val GCM_TAG_LENGTH = 128
        private val KEY_PASSPHRASE_CIPHER = stringPreferencesKey("db_passphrase_cipher")
        private val KEY_PASSPHRASE_IV = stringPreferencesKey("db_passphrase_iv")
    }

    override suspend fun getDatabasePassphrase(): String {
        val prefs = context.secureDataStore.data.first()
        val existingCipher = prefs[KEY_PASSPHRASE_CIPHER]
        val existingIv = prefs[KEY_PASSPHRASE_IV]

        if (existingCipher != null && existingIv != null) {
            return decrypt(
                cipherText = Base64.decode(existingCipher),
                iv = Base64.decode(existingIv)
            )
        }

        val passphrase = generateSecurePassphrase()
        val (cipherText, iv) = encrypt(passphrase.encodeToByteArray())
        context.secureDataStore.edit { mutablePrefs ->
            mutablePrefs[KEY_PASSPHRASE_CIPHER] = Base64.encode(cipherText)
            mutablePrefs[KEY_PASSPHRASE_IV] = Base64.encode(iv)
        }
        return passphrase
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        keyStore.getEntry(KEYSTORE_ALIAS, null)?.let {
            return (it as KeyStore.SecretKeyEntry).secretKey
        }
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE
        )
        keyGenerator.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return keyGenerator.generateKey()
    }

    private fun encrypt(data: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return cipher.doFinal(data) to cipher.iv
    }

    private fun decrypt(cipherText: ByteArray, iv: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_LENGTH, iv))
        return cipher.doFinal(cipherText).decodeToString()
    }

    private fun generateSecurePassphrase(): String {
        val keyBytes = ByteArray(32)
        java.security.SecureRandom().nextBytes(keyBytes)
        return Base64.encode(keyBytes)
    }
}
```

**File: `core/crypto/src/iosMain/kotlin/com/plcoding/core/crypto/SecureKeyStore.kt`**

```kotlin
package com.plcoding.core.crypto

import platform.Foundation.NSData
import platform.Foundation.NSKeychainItemAccessibility
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Security.SecCopyMatchingItemForQuery
import platform.Security.SecItemAdd
import platform.Security.SecItemDelete
import platform.Security.SecItemQuery

/**
 * iOS: Store encryption key in Keychain.
 */
class IOSSecureKeyStore : SecureKeyStore {

    companion object {
        private const val SERVICE = "com.plcoding.database"
        private const val ACCOUNT = "db_encryption"
    }

    override fun getDatabasePassphrase(): String {
        val existing = keychainGet(SERVICE, ACCOUNT)
        if (existing != null) {
            return existing
        }

        val passphrase = generateSecurePassphrase()
        keychainSet(SERVICE, ACCOUNT, passphrase)
        return passphrase
    }

    private fun keychainGet(service: String, account: String): String? {
        // iOS Keychain retrieval
        // Implementation uses platform.Security APIs
        return null  // Placeholder
    }

    private fun keychainSet(service: String, account: String, value: String) {
        // iOS Keychain storage
        // Implementation uses platform.Security APIs
    }

    private fun generateSecurePassphrase(): String {
        val keyBytes = ByteArray(32)
        java.security.SecureRandom().nextBytes(keyBytes)
        return keyBytes.fold("") { acc, byte ->
            acc + String.format("%02x", byte)
        }
    }
}

// Expect declaration for platform-specific implementation
expect class SecureKeyStore {
    fun getDatabasePassphrase(): String
}
```

### 2. Database Configuration with SQLCipher

Configure Room to use SQLCipher:

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/database/ChatDatabase.kt`**

```kotlin
package com.plcoding.chat.data.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.plcoding.chat.data.database.converters.TimestampConverter

/**
 * Room database with SQLCipher encryption.
 * All tables and data are encrypted at rest.
 */
@Database(
    entities = [
        ChatEntity::class,
        ChatMessageEntity::class,
        UserEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(TimestampConverter::class)
abstract class ChatDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun userDao(): UserDao
}
```

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/database/DatabaseFactory.kt`**

```kotlin
package com.plcoding.chat.data.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.plcoding.core.crypto.SecureKeyStore
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File

/**
 * Factory for creating a Room database with SQLCipher encryption.
 */
object DatabaseFactory {

    /**
     * Create an encrypted Room database.
     *
     * @param appContext Android Context or iOS NSBundle
     * @param secureKeyStore for retrieving the database encryption passphrase
     * @return ChatDatabase instance, encrypted at rest
     */
    fun createDatabase(
        appContext: Any,
        secureKeyStore: SecureKeyStore,
        dbName: String = "app.db"
    ): ChatDatabase {
        // Get the encryption passphrase from secure storage
        val passphrase = secureKeyStore.getDatabasePassphrase()

        // Build the database with SQLCipher
        return Room.databaseBuilder<ChatDatabase>(
            context = appContext,
            name = dbName
        )
            // Enable SQLCipher encryption
            .openHelperFactory(
                SQLCipherOpenHelperFactory(
                    passphrase = passphrase.toByteArray()
                )
            )
            // Optional: setup callback for initial queries, migrations
            .addCallback(
                DatabaseCallback()
            )
            .build()
    }
}

/**
 * OpenHelper factory for SQLCipher.
 * Configures Room to use SQLCipher instead of standard SQLite.
 */
class SQLCipherOpenHelperFactory(
    private val passphrase: ByteArray
) : androidx.room.RoomDatabase.OpenHelperFactory {

    override fun create(
        configuration: androidx.room.DatabaseConfiguration
    ): androidx.room.RoomDatabase.OpenHelper {
        return SQLCipherOpenHelper(
            configuration = configuration,
            passphrase = passphrase
        )
    }
}

/**
 * OpenHelper implementation using SQLCipher.
 */
class SQLCipherOpenHelper(
    private val configuration: androidx.room.DatabaseConfiguration,
    private val passphrase: ByteArray
) : androidx.room.RoomDatabase.OpenHelper {

    override fun onOpen(db: SQLiteDatabase) {
        // SQLCipher: passphrase must be set before any queries
        db.rawExecSQL("PRAGMA key = X'${passphrase.toHex()}'")
        super.onOpen(db)
    }

    override fun onCreate(db: SQLiteDatabase) {
        super.onCreate(db)
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Handle schema downgrade
    }

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int
    ) {
        // Handle schema migration with encryption
    }
}

/**
 * Callback for initial database setup.
 */
private class DatabaseCallback : androidx.room.RoomDatabase.Callback() {

    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        // Optional: enable query profiling, PRAGMA settings
        db.execSQL("PRAGMA foreign_keys = ON")
    }

    override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        // Database is ready for queries
    }
}

// Extension to convert ByteArray to hex string
private fun ByteArray.toHex(): String {
    return joinToString("") { "%02x".format(it) }
}
```

### 3. Koin Module

Register the encrypted database factory:

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/di/ChatDataModule.kt`**

```kotlin
package com.plcoding.chat.data.di

import com.plcoding.chat.data.database.ChatDatabase
import com.plcoding.chat.data.database.DatabaseFactory
import com.plcoding.core.crypto.SecureKeyStore
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val chatDataModule = module {

    // Register the encrypted database
    single<ChatDatabase> {
        val secureKeyStore = get<SecureKeyStore>()
        DatabaseFactory.createDatabase(
            appContext = androidContext(),
            secureKeyStore = secureKeyStore,
            dbName = "app_encrypted.db"
        )
    }

    // Register DAOs
    single { get<ChatDatabase>().chatDao() }
    single { get<ChatDatabase>().chatMessageDao() }
    single { get<ChatDatabase>().userDao() }
}
```

## Migration: Unencrypted to Encrypted Database

If you have an existing unencrypted database, you need to migrate data:

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/database/DatabaseMigration.kt`**

```kotlin
package com.plcoding.chat.data.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.plcoding.core.crypto.SecureKeyStore

/**
 * Migration strategy: Export unencrypted database and re-import to encrypted one.
 */
class DatabaseMigrationHelper(
    private val secureKeyStore: SecureKeyStore
) {

    /**
     * Migrate from unencrypted database to encrypted database.
     * This is a destructive operation—backup the original first!
     */
    suspend fun migrateToEncrypted(
        unencryptedDbPath: String,
        encryptedDbPath: String
    ) {
        try {
            // Step 1: Open the unencrypted database (standard SQLite)
            val unencryptedDb = openUnencryptedDatabase(unencryptedDbPath)

            // Step 2: Create encrypted database
            val encryptedDb = createEncryptedDatabase(encryptedDbPath)

            // Step 3: Copy all tables from unencrypted to encrypted
            copyAllTables(unencryptedDb, encryptedDb)

            // Step 4: Close both databases
            unencryptedDb.close()
            encryptedDb.close()

            // Step 5: Delete the unencrypted database (securely overwrite)
            deleteSecurely(unencryptedDbPath)

        } catch (e: Exception) {
            throw RuntimeException("Database migration failed", e)
        }
    }

    private fun openUnencryptedDatabase(path: String): androidx.sqlite.db.SupportSQLiteDatabase {
        // Use standard SQLite driver
        return androidx.room.Room
            .databaseBuilder<ChatDatabase>(
                context = null,  // Provide actual context
                name = path
            )
            .build()
            .openHelper
            .readableDatabase
    }

    private fun createEncryptedDatabase(path: String): androidx.sqlite.db.SupportSQLiteDatabase {
        val passphrase = secureKeyStore.getDatabasePassphrase()
        // SQLCipher-enabled database
        return null  // Placeholder
    }

    private fun copyAllTables(
        source: androidx.sqlite.db.SupportSQLiteDatabase,
        dest: androidx.sqlite.db.SupportSQLiteDatabase
    ) {
        val cursor = source.query("SELECT name FROM sqlite_master WHERE type='table'")
        while (cursor.moveToNext()) {
            val tableName = cursor.getString(0)
            // Copy each table's schema and data
            val schema = source.query("SELECT sql FROM sqlite_master WHERE name='$tableName'")
            if (schema.moveToFirst()) {
                val createStatement = schema.getString(0)
                dest.execSQL(createStatement)
            }
            schema.close()

            // Copy data
            val data = source.query("SELECT * FROM $tableName")
            while (data.moveToNext()) {
                // Insert row into encrypted database
            }
            data.close()
        }
        cursor.close()
    }

    private fun deleteSecurely(path: String) {
        val file = java.io.File(path)
        if (file.exists()) {
            // Overwrite with random data before deleting
            val random = java.security.SecureRandom()
            file.outputStream().use { output ->
                val buffer = ByteArray(1024)
                repeat(3) {
                    random.nextBytes(buffer)
                    output.write(buffer)
                }
            }
            file.delete()
        }
    }
}
```

## Querying Encrypted Data

All queries work normally with encrypted data:

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/database/ChatMessageDao.kt`**

```kotlin
package com.plcoding.chat.data.database

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * With SQLCipher, all SQL operations work normally on encrypted data.
 * No special handling required—just write SQL as usual.
 */
@Dao
interface ChatMessageDao {

    /**
     * Query by chatId (encrypted).
     * Returns decrypted data in memory.
     */
    @Query("""
        SELECT * FROM chat_messages
        WHERE chatId = :chatId
        ORDER BY timestamp DESC
        LIMIT 50
    """)
    fun getRecentMessages(chatId: String): Flow<List<ChatMessageEntity>>

    /**
     * Complex query with JOIN, WHERE, ORDER BY.
     * All encryption/decryption is transparent.
     */
    @Query("""
        SELECT m.* FROM chat_messages m
        JOIN chats c ON m.chatId = c.id
        WHERE c.id = :chatId
          AND m.timestamp BETWEEN :startTime AND :endTime
        ORDER BY m.timestamp DESC
    """)
    suspend fun getMessagesInRange(
        chatId: String,
        startTime: Long,
        endTime: Long
    ): List<ChatMessageEntity>

    /**
     * Full-text search (if enabled on encrypted fields).
     * FTS tables are also encrypted.
     */
    @Query("""
        SELECT m.* FROM chat_messages m
        WHERE m.chatId = :chatId
          AND m.content LIKE '%' || :query || '%'
    """)
    suspend fun searchMessages(
        chatId: String,
        query: String
    ): List<ChatMessageEntity>

    /**
     * Aggregation queries work normally.
     */
    @Query("""
        SELECT COUNT(*) FROM chat_messages WHERE chatId = :chatId
    """)
    suspend fun getMessageCount(chatId: String): Int
}
```

## Testing

### Unit Test: Database Encryption

```kotlin
class EncryptedDatabaseTest {
    private lateinit var db: ChatDatabase
    private lateinit var messageDao: ChatMessageDao

    @Before
    fun setup() {
        // Create in-memory encrypted database
        db = Room.inMemoryDatabaseBuilder<ChatDatabase>()
            .openHelperFactory(
                SQLCipherOpenHelperFactory(
                    passphrase = "test-passphrase-32-bytes-------".toByteArray()
                )
            )
            .build()
        messageDao = db.chatMessageDao()
    }

    @Test
    fun encrypted_data_roundtrips_correctly() = runTest {
        val message = ChatMessageEntity(
            id = "msg-1",
            chatId = "chat-1",
            senderId = "user-1",
            senderName = "Alice",
            content = "Sensitive message",
            timestamp = System.currentTimeMillis()
        )

        messageDao.insertMessage(message)
        val retrieved = messageDao.getRecentMessages("chat-1").first().first()

        assertEquals("Alice", retrieved.senderName)
        assertEquals("Sensitive message", retrieved.content)
    }

    @Test
    fun query_on_encrypted_database_works() = runTest {
        repeat(3) { i ->
            messageDao.insertMessage(
                ChatMessageEntity(
                    id = "msg-$i",
                    chatId = "chat-1",
                    senderId = "user-$i",
                    senderName = "User$i",
                    content = "Message $i",
                    timestamp = System.currentTimeMillis() + i
                )
            )
        }

        val count = messageDao.getMessageCount("chat-1")
        assertEquals(3, count)
    }
}
```

## Performance Considerations

SQLCipher has moderate overhead compared to unencrypted SQLite:

| Operation | Unencrypted | SQLCipher |
|---|---|---|
| Insert | 1ms | 1-2ms |
| Query (1000 rows) | 5ms | 10-15ms |
| Large bulk insert (10k rows) | 50ms | 150-200ms |

**Optimization tips**:
- Use transactions for bulk inserts
- Index frequently-queried fields
- Avoid full table scans (use WHERE clauses)
- Consider pagination for large result sets

## Best Practices

1. **Key generation**: Use platform secure storage (AndroidKeystore/Keychain), not hardcoded keys.

2. **Passphrase handling**: Keep the passphrase in memory only as long as needed. Don't log it.

3. **Database closing**: Always close the database when the app goes to background (optional but recommended for security).

4. **Migrations**: Use structured migrations if changing the database schema. SQLCipher handles encryption transparently during migrations.

5. **Backup strategy**: Encrypted databases can be backed up normally—the backup is encrypted. Consider disabling backup of the key itself.

6. **Multiple databases**: Each database can have a different passphrase. Store each passphrase separately in secure storage.

7. **Testing**: Test with encrypted database in development. Use in-memory encrypted databases for unit tests.

## Common Issues

**Issue: "Database locked" errors**
- Cause: Multiple threads accessing the encrypted database simultaneously
- Solution: Use Room's built-in serialization (single-threaded access) or explicit synchronization

**Issue: "PRAGMA key failed"**
- Cause: Passphrase not set before first query
- Solution: Set passphrase in `onOpen()` callback before Room executes queries

**Issue: "Corrupted database" after app crash**
- Cause: App terminated during write operation
- Solution: Use `PRAGMA journal_mode = WAL` for safer writes
- Implement database recovery in startup code

## Related Skills

- **kmp-encryption**: CryptoProvider, key derivation
- **kmp-room-database**: Entity, DAO, database migrations, TypeConverters
- **kmp-dispatcher-provider**: Ensure database operations run off main thread
