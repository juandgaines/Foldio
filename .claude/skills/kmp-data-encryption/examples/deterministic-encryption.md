# Deterministic Encryption for Lookups

Use deterministic encryption to enable exact-match SQL queries on encrypted data without revealing the plaintext. Same plaintext always produces the same ciphertext, allowing WHERE clauses like `WHERE encrypted_email = hash("user@example.com")`.

## Use Case

You have a user directory and want to:
1. Look up a user by email without decrypting all records
2. Detect duplicate emails (prevent two accounts with same email)
3. Store the actual email encrypted separately for detail views
4. Enable queries like: `SELECT * FROM users WHERE emailHash = ?`

```
UserEntity:
  id: "user-123"                      (Plain: PK)
  emailHash: "abc123..."              (Deterministic: queryable)
  email: (encrypted)                  (Randomized: detail)
  name: (encrypted)                   (Randomized: detail)
  phone: (encrypted)                  (Randomized: detail)
```

## Security Tradeoff

**Deterministic encryption reveals equality**: If two records have the same `emailHash`, an attacker knows they share the same email. This is acceptable for lookup fields because:
- Email is often public or sent in plaintext over the network
- You need the lookup capability
- It's better than storing plaintext

**Avoid deterministic encryption for**:
- High-cardinality data (IDs, UUIDs, random strings)
- Frequently-changing values
- Highly sensitive data where even equality leakage matters

## Implementation

### 1. Create a Deterministic Encryption Helper

Use HMAC-SHA256 for deterministic hashing. The key is derived from the device's master key.

**File: `core/crypto/src/commonMain/kotlin/com/plcoding/core/crypto/DeterministicEncryption.kt`**

```kotlin
package com.plcoding.core.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Deterministic encryption for lookup fields.
 * Same plaintext always produces the same hash.
 * Cannot be reversed (one-way hash).
 *
 * Use for: email lookups, username searches (exact match only)
 * Do NOT use for: passwords (use bcrypt/PBKDF2), sensitive data requiring reversibility
 */
@OptIn(ExperimentalEncodingApi::class)
class DeterministicEncryption(private val masterKey: ByteArray) {

    /**
     * Hash a value deterministically using HMAC-SHA256.
     * Always returns the same hash for the same input.
     */
    fun hash(value: String): String {
        val hmac = Mac.getInstance("HmacSHA256")
        val secretKey = SecretKeySpec(masterKey, 0, masterKey.size, "HmacSHA256")
        hmac.init(secretKey)

        val hash = hmac.doFinal(value.encodeToByteArray())
        return Base64.encode(hash)
    }

    /**
     * Verify that a plaintext value matches a stored hash.
     */
    fun verify(plaintext: String, hash: String): Boolean {
        return hash(plaintext) == hash
    }
}
```

### 2. Create TypeConverters for Hashed Fields

**File: `core/crypto/src/commonMain/kotlin/com/plcoding/core/crypto/HashedStringConverter.kt`**

```kotlin
package com.plcoding.core.crypto

import androidx.room.TypeConverter

/**
 * Room TypeConverter for deterministically hashing String fields.
 * Stores the hash in the database, not the plaintext.
 * Use only for lookup fields that don't need to be decrypted.
 */
class HashedStringConverter(private val deterministic: DeterministicEncryption) {

    @TypeConverter
    fun hash(value: String?): String? {
        return value?.let { deterministic.hash(it) }
    }

    // Note: No decrypt function—hashes are one-way
}
```

### 3. Entity with Mixed Encryption

Store both the deterministic hash (for lookups) and encrypted detail fields:

**File: `feature/auth/data/src/commonMain/kotlin/com/plcoding/auth/data/database/UserEntity.kt`**

```kotlin
package com.plcoding.auth.data.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverters
import com.plcoding.core.crypto.HashedStringConverter
import com.plcoding.core.crypto.EncryptedStringConverter

/**
 * Entity combining:
 *  - emailHash: deterministic (queryable, one-way hash)
 *  - email, name, phone: encrypted (randomized, must decrypt to read)
 */
@Entity(tableName = "users")
@TypeConverters(
    HashedStringConverter::class,
    EncryptedStringConverter::class
)
data class UserEntity(
    @PrimaryKey
    val id: String,

    // Deterministic hash of email—queryable, cannot be reversed
    val emailHash: String,

    // Encrypted detail fields—must decrypt to read, cannot be queried
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val email: String,

    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val name: String,

    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val phone: String?,

    // Plain metadata
    val createdAt: Long,
    val updatedAt: Long,
    val isActive: Boolean = true
)
```

### 4. DAO with Deterministic Lookups

Use the hash in WHERE clauses:

**File: `feature/auth/data/src/commonMain/kotlin/com/plcoding/auth/data/database/UserDao.kt`**

```kotlin
package com.plcoding.auth.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {

    /**
     * Insert user.
     * Room hashes the email before storing emailHash.
     * Room encrypts email, name, phone before storing.
     */
    @Insert
    suspend fun insertUser(user: UserEntity)

    /**
     * Find user by email without decrypting all records.
     * Query by hash of the email.
     */
    @Query("SELECT * FROM users WHERE emailHash = :emailHash LIMIT 1")
    suspend fun findUserByEmailHash(emailHash: String): UserEntity?

    /**
     * Convenience: pass plaintext email, and let the caller hash it.
     * (See the service layer below for the wrapper function)
     */

    /**
     * Check if an email already exists (duplicate detection).
     * Returns true if a user with this emailHash exists.
     */
    @Query("SELECT COUNT(*) > 0 FROM users WHERE emailHash = :emailHash")
    suspend fun emailExists(emailHash: String): Boolean

    /**
     * Get all users (decrypt all fields).
     */
    @Query("SELECT * FROM users WHERE isActive = 1 ORDER BY createdAt DESC")
    fun getAllActiveUsers(): Flow<List<UserEntity>>

    /**
     * Update user.
     * Room re-hashes and re-encrypts the fields.
     */
    @Update
    suspend fun updateUser(user: UserEntity)
}
```

### 5. Service Layer with Hashing

Wrap the DAO to handle hashing before queries:

**File: `feature/auth/data/src/commonMain/kotlin/com/plcoding/auth/data/AuthRepository.kt`**

```kotlin
package com.plcoding.auth.data

import com.plcoding.auth.domain.User
import com.plcoding.auth.domain.AuthError
import com.plcoding.core.crypto.DeterministicEncryption
import com.plcoding.core.crypto.CryptoProvider
import com.plcoding.core.domain.Result
import com.plcoding.auth.data.database.UserDao
import com.plcoding.auth.data.database.UserEntity

/**
 * Repository layer handles hashing and encryption/decryption.
 */
class AuthRepository(
    private val userDao: UserDao,
    private val deterministic: DeterministicEncryption,
    private val crypto: CryptoProvider
) {

    /**
     * Look up user by plaintext email.
     * 1. Hash the email
     * 2. Query by hash
     * 3. Decrypt the returned fields
     */
    suspend fun findUserByEmail(email: String): Result<User?, AuthError> {
        return try {
            val emailHash = deterministic.hash(email)
            val userEntity = userDao.findUserByEmailHash(emailHash)

            if (userEntity == null) {
                Result.Success(null)
            } else {
                Result.Success(userEntity.toDomain())
            }
        } catch (e: Exception) {
            Result.Failure(AuthError.RepositoryError(e.message ?: "Unknown error"))
        }
    }

    /**
     * Check if email is already taken.
     */
    suspend fun emailExists(email: String): Result<Boolean, AuthError> {
        return try {
            val emailHash = deterministic.hash(email)
            val exists = userDao.emailExists(emailHash)
            Result.Success(exists)
        } catch (e: Exception) {
            Result.Failure(AuthError.RepositoryError(e.message ?: "Unknown error"))
        }
    }

    /**
     * Create a new user.
     * Hash the email, encrypt name/phone before storing.
     */
    suspend fun createUser(
        email: String,
        name: String,
        phone: String? = null
    ): Result<User, AuthError> {
        return try {
            // Check duplicate
            val exists = userDao.emailExists(deterministic.hash(email))
            if (exists) {
                return Result.Failure(AuthError.EmailAlreadyExists)
            }

            val now = System.currentTimeMillis()
            val entity = UserEntity(
                id = generateId(),
                emailHash = deterministic.hash(email),  // One-way hash
                email = email,                           // Will be encrypted by TypeConverter
                name = name,                             // Will be encrypted by TypeConverter
                phone = phone,                           // Will be encrypted by TypeConverter
                createdAt = now,
                updatedAt = now
            )

            userDao.insertUser(entity)
            Result.Success(entity.toDomain())
        } catch (e: Exception) {
            Result.Failure(AuthError.RepositoryError(e.message ?: "Unknown error"))
        }
    }

    /**
     * Update user email.
     * Recalculate the hash.
     */
    suspend fun updateUserEmail(
        userId: String,
        newEmail: String
    ): Result<Unit, AuthError> {
        return try {
            // Check if new email is taken by another user
            val exists = userDao.emailExists(deterministic.hash(newEmail))
            if (exists) {
                return Result.Failure(AuthError.EmailAlreadyExists)
            }

            // This would require fetching, updating, and saving
            // Left as exercise—use transactions for atomicity
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Failure(AuthError.RepositoryError(e.message ?: "Unknown error"))
        }
    }

    private fun generateId(): String = java.util.UUID.randomUUID().toString()
}

// Domain mappers (decrypt fields automatically by Room)
fun UserEntity.toDomain(): User {
    return User(
        id = id,
        email = email,  // Already decrypted by Room
        name = name,    // Already decrypted by Room
        phone = phone,
        createdAt = createdAt
    )
}
```

### 6. Koin Module

Register the deterministic encryption helper:

**File: `core/crypto/src/commonMain/kotlin/com/plcoding/core/crypto/di/CryptoModule.kt`**

```kotlin
package com.plcoding.core.crypto.di

import com.plcoding.core.crypto.CryptoProvider
import com.plcoding.core.crypto.DeterministicEncryption
import com.plcoding.core.crypto.HashedStringConverter
import com.plcoding.core.crypto.EncryptedStringConverter
import org.koin.dsl.module

val cryptoModule = module {

    // Provide CryptoProvider
    single { CryptoProvider() }

    // Provide DeterministicEncryption with master key from CryptoProvider
    single {
        val crypto = get<CryptoProvider>()
        val masterKey = crypto.getMasterKey()  // Assume this method exists
        DeterministicEncryption(masterKey)
    }

    // TypeConverters for Room
    single { HashedStringConverter(get<DeterministicEncryption>()) }
    single { EncryptedStringConverter(get<CryptoProvider>()) }
}
```

## Testing

### Unit Test: Hash Determinism

```kotlin
class DeterministicEncryptionTest {
    private lateinit var deterministic: DeterministicEncryption

    @Before
    fun setup() {
        val masterKey = ByteArray(32) { 0x42 }  // Fixed key for testing
        deterministic = DeterministicEncryption(masterKey)
    }

    @Test
    fun same_plaintext_produces_same_hash() {
        val plaintext = "user@example.com"
        val hash1 = deterministic.hash(plaintext)
        val hash2 = deterministic.hash(plaintext)

        assertEquals(hash1, hash2)
    }

    @Test
    fun different_plaintext_produces_different_hash() {
        val hash1 = deterministic.hash("user1@example.com")
        val hash2 = deterministic.hash("user2@example.com")

        assertNotEquals(hash1, hash2)
    }

    @Test
    fun verify_matches_correct_hash() {
        val plaintext = "secret@example.com"
        val hash = deterministic.hash(plaintext)

        assertTrue(deterministic.verify(plaintext, hash))
    }

    @Test
    fun verify_rejects_wrong_plaintext() {
        val hash = deterministic.hash("secret@example.com")

        assertFalse(deterministic.verify("wrong@example.com", hash))
    }
}
```

### Integration Test: Email Lookup

```kotlin
class UserDaoTest {
    private lateinit var db: AuthDatabase
    private lateinit var userDao: UserDao
    private lateinit var deterministic: DeterministicEncryption

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder<AuthDatabase>().build()
        userDao = db.userDao()

        val masterKey = ByteArray(32) { 0x42 }
        deterministic = DeterministicEncryption(masterKey)
    }

    @Test
    fun find_user_by_email_hash() = runTest {
        val email = "alice@example.com"
        val user = UserEntity(
            id = "user-1",
            emailHash = deterministic.hash(email),
            email = email,  // Will be encrypted
            name = "Alice",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )

        userDao.insertUser(user)

        // Query by hash
        val emailHash = deterministic.hash(email)
        val found = userDao.findUserByEmailHash(emailHash)

        assertNotNull(found)
        assertEquals("alice@example.com", found!!.email)  // Decrypted by Room
    }

    @Test
    fun email_exists_returns_true_for_duplicate() = runTest {
        val email = "bob@example.com"
        val user = UserEntity(
            id = "user-2",
            emailHash = deterministic.hash(email),
            email = email,
            name = "Bob",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )

        userDao.insertUser(user)

        val emailHash = deterministic.hash(email)
        val exists = userDao.emailExists(emailHash)

        assertTrue(exists)
    }
}
```

## Best Practices

1. **Hash email before querying**: Always hash the plaintext email in the repository layer before passing to DAO.

2. **Store both hash and encrypted detail**: The hash enables queries; the encrypted field contains the actual value for display.

3. **Use appropriate algorithms**:
   - HMAC-SHA256: fast, deterministic, good for general lookups
   - PBKDF2: slower (by design), good for passwords (not covered here)

4. **Limit deterministic fields**: Only use deterministic hashing for lookup fields. Keep most sensitive data randomized (Strategy 1).

5. **Document tradeoffs**: Note in code comments that emails are hashed (equality visible) but necessary for duplicate detection.

6. **Combine with randomized encryption**: Store encrypted copies of all sensitive fields (email, phone) alongside the hashes. This gives you lookup capability without exposing plaintext.

7. **Transactions for write operations**: When updating email, wrap the read-check-update in a database transaction to prevent race conditions.

## Common Issues

**Issue: "I need to search by email (exact match) but the hash doesn't match"**
- Cause: Likely hashing different values (different encoding, whitespace, case).
- Solution: Normalize email (lowercase, trim) before hashing.

```kotlin
fun normalizeEmail(email: String): String = email.trim().lowercase()

// Before hashing:
val hash = deterministic.hash(normalizeEmail(email))
```

**Issue: "I need partial matches (LIKE queries) but deterministic encryption prevents that"**
- Solution: Use full-database encryption (Strategy 3, SQLCipher) instead. Deterministic encryption only supports exact matches.

**Issue: "Two users have the same hash but different emails"**
- Cause: Hash collision or incorrect use of deterministic encryption for non-lookup purposes.
- Solution: Only use deterministic hashing for single, specific lookup fields. Validate the input before hashing.

## Related Skills

- **kmp-encryption**: CryptoProvider, key management, master key derivation
- **kmp-room-database**: Entity, DAO, TypeConverter patterns
- **kmp-auth**: User authentication (often uses email lookup)
