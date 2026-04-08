# Encryption Strategy Decision Guide

## Strategy 1: Per-Field TypeConverter Encryption

### When to use:
- Storing sensitive content that won't be queried (message bodies, notes, secrets)
- High performance needed (no DB-level decryption overhead)
- Mixing encrypted and plain fields in the same entity (encrypt PII, keep timestamps/IDs plain for queries)

### When NOT to use:
- You need to query/filter the encrypted field
- You need to sort by the encrypted field
- The entire database is sensitive (use SQLCipher instead)

### Implementation:
1. Create a TypeConverter that uses CryptoProvider to encrypt/decrypt
2. Annotate fields with `@ColumnInfo(typeAffinity = ColumnInfo.BLOB)`
3. Add `@TypeConverters(EncryptedStringConverter::class)` to the entity or database
4. Room handles encryption/decryption transparently on read/write

### Security model:
- Randomized encryption (random IV per value) — different ciphertexts for same plaintext
- Cannot be queried at the SQL level
- Resistant to equality attacks

---

## Strategy 2: Deterministic Encryption for Lookups

### When to use:
- Lookup-by-email or lookup-by-username without decrypting all records
- Duplicate detection (check if email already exists)
- Exact-match searches only (no partial match, no LIKE)
- Combining queryable + non-queryable encrypted fields in one entity

### When NOT to use:
- You need partial-match searches (LIKE queries)
- You need range queries or sorting
- You're storing frequently-changing values (reveals frequency patterns)
- Security is critical and equality attacks are a concern

### Implementation:
1. Create a separate field using deterministic encryption (HMAC-SHA256 or deterministic AES)
2. Keep detail fields encrypted with randomized encryption (Strategy 1)
3. Index the deterministic field for fast lookups
4. In DAOs: query by deterministic field, decrypt detail fields in memory

### Security tradeoff:
Deterministic encryption reveals when two records have the same value. Use only for low-entropy data or fields that leak via other means.

---

## Strategy 3: SQLCipher Full-Database Encryption

### When to use:
- All data is sensitive (medical records, financial data, HIPAA/GDPR compliance)
- Need full SQL capabilities with encrypted data (queries, sorting, pagination)
- Compliance requirements mandate encryption at rest
- Protecting against device theft or forensic recovery

### When NOT to use:
- Only some fields need encryption (use Strategy 1, lighter overhead)
- Performance is critical and database overhead is a concern
- Key management complexity is unacceptable

### Implementation:
1. Add SQLCipher dependency (`net.zetetic:android-database-sqlcipher`)
2. Configure Room with `SupportFactory(passphrase)` instead of default database factory
3. Derive the passphrase from AndroidKeystore/iOS Keychain
4. Handle key rotation and migration from unencrypted to encrypted database

### Security model:
- Page-level encryption (SQLite pages encrypted before disk write)
- All SQL operations transparent
- Master key stored in platform secure storage
- Resistant to full-device theft and forensic recovery

---

## Scenario Examples

### Chat app with messages:
- **Encrypt content but allow timestamp sorting** → Strategy 1 (encrypt `content`/`senderName`, keep `timestamp`/`chatId` plain)
- **Search by user email** → Strategy 2 (store deterministic hash of email)
- **GDPR compliance for all data** → Strategy 3 (SQLCipher)

### Notes app:
- **View/download only (no search)** → Strategy 1
- **Search by title** → Title: Strategy 2, Content: Strategy 1
- **Search/filter/sort everything** → Strategy 3

---

## Common Patterns

### Mixed encrypted/plain fields
```kotlin
@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,           // Plain: PK
    val chatId: String,                   // Plain: queryable
    val timestamp: Long,                  // Plain: ORDER BY
    val content: String,                  // Encrypted: random IV
    val senderName: String                // Encrypted: random IV
)
```

### Encryption + deterministic lookup
```kotlin
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val emailHash: String,                // Deterministic: queryable
    val email: String,                    // Encrypted: detail
    val name: String                      // Encrypted: detail
)
```

---

## Implementation Checklist

- [ ] Choose encryption strategy based on query requirements
- [ ] For Strategy 1: Create TypeConverter class using CryptoProvider
- [ ] For Strategy 2: Implement deterministic encryption function (HMAC-SHA256)
- [ ] For Strategy 3: Add SQLCipher dependency, configure SupportFactory, derive key
- [ ] Add `@TypeConverters` annotation to Entity or Database class
- [ ] Create Koin module to provide encrypted converters/crypto provider
- [ ] Test encrypt/decrypt roundtrip
- [ ] Test database queries work on unencrypted fields
- [ ] For Strategy 3: Test key derivation and database unlocking on app restart
