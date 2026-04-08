# Per-Field TypeConverter Encryption

Encrypt individual Room database fields using TypeConverters and CryptoProvider. Fields are encrypted on write and decrypted on read, transparently.

## Use Case

You have a chat application and want to encrypt message content and sender names, but keep timestamps and chat IDs plain for queries and sorting:

```
MessageEntity:
  id: "msg-123"              (Plain: primary key)
  chatId: "chat-456"         (Plain: used in WHERE queries)
  timestamp: 1712000000      (Plain: used in ORDER BY DESC for pagination)
  content: "Hello world"     (ENCRYPTED: sensitive, not queried)
  senderName: "Alice"        (ENCRYPTED: PII, not queried)
```

## Implementation

### 1. Create the TypeConverter Class

TypeConverters intercept Room's read/write operations. The `CryptoProvider` handles the actual encryption.

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/encryption/EncryptedStringConverter.kt`**

```kotlin
package com.plcoding.chat.data.encryption

import androidx.room.TypeConverter
import com.plcoding.core.crypto.CryptoProvider

/**
 * Room TypeConverter for encrypting/decrypting String fields.
 * Encryption uses randomized IV (different ciphertext for same plaintext).
 * Cannot be queried at the SQL level—use only for read/write operations.
 */
class EncryptedStringConverter(private val crypto: CryptoProvider) {

    /**
     * Encrypts a String to ByteArray for storage.
     * Called by Room when writing to database.
     */
    @TypeConverter
    fun encrypt(value: String?): ByteArray? {
        return value?.let {
            crypto.encrypt(it.encodeToByteArray())
        }
    }

    /**
     * Decrypts a ByteArray back to String.
     * Called by Room when reading from database.
     */
    @TypeConverter
    fun decrypt(encrypted: ByteArray?): String? {
        return encrypted?.let {
            crypto.decrypt(it).decodeToString()
        }
    }
}
```

### 2. Optional: TypeConverter for ByteArray Fields

If you're storing raw bytes (e.g., serialized protobuf or JSON), use this:

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/encryption/EncryptedBytesConverter.kt`**

```kotlin
package com.plcoding.chat.data.encryption

import androidx.room.TypeConverter
import com.plcoding.core.crypto.CryptoProvider

/**
 * Room TypeConverter for encrypting/decrypting ByteArray fields.
 */
class EncryptedBytesConverter(private val crypto: CryptoProvider) {

    @TypeConverter
    fun encrypt(value: ByteArray?): ByteArray? {
        return value?.let { crypto.encrypt(it) }
    }

    @TypeConverter
    fun decrypt(encrypted: ByteArray?): ByteArray? {
        return encrypted?.let { crypto.decrypt(it) }
    }
}
```

### 3. Define the Entity with Mixed Fields

Some fields encrypted, some plain for queries:

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/database/ChatMessageEntity.kt`**

```kotlin
package com.plcoding.chat.data.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.plcoding.chat.data.encryption.EncryptedStringConverter
import kotlinx.datetime.Instant

/**
 * Entity with selective encryption:
 *  - chatId, timestamp, senderId: PLAIN (used for queries, sorting, pagination)
 *  - content, senderName: ENCRYPTED (sensitive, not queried)
 */
@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chatId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
@TypeConverters(EncryptedStringConverter::class)
data class ChatMessageEntity(
    @PrimaryKey
    val id: String,

    // Plain fields: used in WHERE, ORDER BY, JOIN
    val chatId: String,
    val senderId: String,
    val timestamp: Long,  // Unix milliseconds for sorting

    // Encrypted fields: stored as BLOB, cannot be queried
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val content: String,

    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val senderName: String,

    // Optional: metadata that might be plain or encrypted depending on use
    val isEdited: Boolean = false,
    val isPinned: Boolean = false
)
```

### 4. DAO Methods

DAOs work normally—Room handles encryption/decryption:

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/database/ChatMessageDao.kt`**

```kotlin
package com.plcoding.chat.data.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {

    /**
     * Insert message. Room encrypts content and senderName automatically.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    /**
     * Get all messages for a chat, ordered by timestamp (DESC = newest first).
     * Room decrypts content and senderName automatically.
     */
    @Query("SELECT * FROM chat_messages WHERE chatId = :chatId ORDER BY timestamp DESC")
    fun getMessagesForChat(chatId: String): Flow<List<ChatMessageEntity>>

    /**
     * Paginated query: get last 20 messages before a given timestamp.
     * Room decrypts all fields automatically.
     */
    @Query("""
        SELECT * FROM chat_messages
        WHERE chatId = :chatId AND timestamp < :beforeTimestamp
        ORDER BY timestamp DESC
        LIMIT 20
    """)
    suspend fun getMessagesBefore(
        chatId: String,
        beforeTimestamp: Long
    ): List<ChatMessageEntity>

    /**
     * Count messages in a chat (works on plain fields).
     */
    @Query("SELECT COUNT(*) FROM chat_messages WHERE chatId = :chatId")
    suspend fun getMessageCount(chatId: String): Int

    /**
     * Update a message. Room encrypts content automatically.
     */
    @Update
    suspend fun updateMessage(message: ChatMessageEntity)

    /**
     * Delete a message.
     */
    @Delete
    suspend fun deleteMessage(message: ChatMessageEntity)
}
```

## Koin Module Setup

Register the encrypted converter and crypto provider:

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/di/ChatDataModule.kt`**

```kotlin
package com.plcoding.chat.data.di

import androidx.room.Room
import com.plcoding.chat.data.database.ChatDatabase
import com.plcoding.chat.data.encryption.EncryptedStringConverter
import com.plcoding.core.crypto.CryptoProvider  // From kmp-encryption skill
import org.koin.dsl.module

val chatDataModule = module {

    // Provide CryptoProvider (from kmp-encryption skill)
    // Assumes it's already registered in core:data module

    // Provide the encrypted converter
    single { EncryptedStringConverter(crypto = get<CryptoProvider>()) }

    // Provide Room database
    single {
        Room.databaseBuilder<ChatDatabase>(
            name = "chirp.db"
        )
            .build()
    }

    // Provide DAOs
    single { get<ChatDatabase>().chatMessageDao() }
    single { get<ChatDatabase>().chatDao() }
}
```

## Data Mapping

When converting between Room entities and domain models, encrypted fields are already decrypted by Room:

**File: `feature/chat/data/src/commonMain/kotlin/com/plcoding/chat/data/mappers/ChatMessageMappers.kt`**

```kotlin
package com.plcoding.chat.data.mappers

import com.plcoding.chat.data.database.ChatMessageEntity
import com.plcoding.chat.domain.ChatMessage
import kotlinx.datetime.Instant

/**
 * Convert Room entity to domain model.
 * Entity.content is already decrypted by Room's TypeConverter.
 */
fun ChatMessageEntity.toDomain(): ChatMessage {
    return ChatMessage(
        id = id,
        chatId = chatId,
        senderId = senderId,
        senderName = senderName,  // Already decrypted by Room
        content = content,          // Already decrypted by Room
        timestamp = Instant.fromEpochMilliseconds(timestamp),
        isEdited = isEdited,
        isPinned = isPinned
    )
}

/**
 * Convert domain model to Room entity.
 * Room's TypeConverter will encrypt content and senderName on insert.
 */
fun ChatMessage.toEntity(): ChatMessageEntity {
    return ChatMessageEntity(
        id = id,
        chatId = chatId,
        senderId = senderId,
        senderName = senderName,  // Will be encrypted by Room
        content = content,          // Will be encrypted by Room
        timestamp = timestamp.toEpochMilliseconds(),
        isEdited = isEdited,
        isPinned = isPinned
    )
}
```

## Testing

### Unit Test: Encrypt/Decrypt Roundtrip

```kotlin
class EncryptedStringConverterTest {
    private lateinit var crypto: CryptoProvider
    private lateinit var converter: EncryptedStringConverter

    @Before
    fun setup() {
        crypto = CryptoProvider()  // Initialize from kmp-encryption
        converter = EncryptedStringConverter(crypto)
    }

    @Test
    fun encrypt_decrypt_returns_original_string() {
        val original = "Hello, World!"
        val encrypted = converter.encrypt(original)
        val decrypted = converter.decrypt(encrypted)

        assertEquals(original, decrypted)
    }

    @Test
    fun encrypt_same_plaintext_produces_different_ciphertexts() {
        val original = "Secret"
        val encrypted1 = converter.encrypt(original)
        val encrypted2 = converter.encrypt(original)

        // Different ciphertexts (random IV)
        assertNotEquals(
            encrypted1?.contentHashCode(),
            encrypted2?.contentHashCode()
        )
    }

    @Test
    fun null_input_returns_null() {
        assertEquals(null, converter.encrypt(null))
        assertEquals(null, converter.decrypt(null))
    }
}
```

### Integration Test: Database Roundtrip

```kotlin
class ChatMessageDatabaseTest {
    private lateinit var db: ChatDatabase
    private lateinit var messageDao: ChatMessageDao

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder<ChatDatabase>().build()
        messageDao = db.chatMessageDao()
    }

    @Test
    fun insert_and_retrieve_encrypted_message() = runTest {
        val message = ChatMessageEntity(
            id = "msg-1",
            chatId = "chat-1",
            senderId = "user-1",
            senderName = "Alice",  // Will be encrypted
            content = "Sensitive message",  // Will be encrypted
            timestamp = System.currentTimeMillis()
        )

        messageDao.insertMessage(message)
        val retrieved = messageDao.getMessagesForChat("chat-1").first().first()

        // Content and senderName are decrypted by Room
        assertEquals("Sensitive message", retrieved.content)
        assertEquals("Alice", retrieved.senderName)
    }
}
```

## Best Practices

1. **Encrypt-at-write, decrypt-at-read**: TypeConverters handle this transparently. Don't encrypt elsewhere.

2. **Keep queryable fields plain**: Any field used in WHERE, ORDER BY, or JOIN must be unencrypted. Encrypt only read-only content.

3. **Use random IV**: CryptoProvider should use a random IV for each encryption (default behavior). Deterministic encryption (Strategy 2) is a separate approach.

4. **Test roundtrip**: Ensure encrypt → decrypt yields the original value.

5. **Document encrypted fields**: Clearly mark which fields are encrypted and why, as in the entity comment above.

6. **Handle null values**: TypeConverters must gracefully handle null inputs (as shown in the examples).

7. **Performance**: TypeConverter encryption has good performance for moderate data volumes. For very large fields or bulk operations, consider batching or full-database encryption (Strategy 3).

## Common Issues

**Issue: "I can't search the encrypted content field"**
- Solution: Encrypted fields cannot be queried. If you need full-text search, either:
  - Keep a searchable plaintext field (use Strategy 2 with deterministic hashing for lookups)
  - Use SQLCipher (Strategy 3) to encrypt the whole DB while keeping SQL capabilities

**Issue: "Encryption/decryption is slow"**
- Cause: Likely on the main thread. Use Dispatcher.IO for database operations (not blocking).
- Solution: Ensure Room queries run on background threads via coroutines.

**Issue: "TypeConverter is called twice per value"**
- Expected behavior. Room calls `encrypt` on write and `decrypt` on read. This is normal.

## Related Skills

- **kmp-encryption**: CryptoProvider implementation, key derivation, secure random
- **kmp-room-database**: Entity, DAO, database migrations
- **kmp-dispatcher-provider**: Off-main-thread database access
- **kmp-pagination**: Use plain fields (timestamp, ID) for pagination with encrypted content fields
