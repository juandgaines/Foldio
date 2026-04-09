---
name: kmp-room-database
description: Set up Room database with entities, DAOs, TypeConverters, and migrations. Use when creating database tables, adding DAOs, writing migrations, or configuring Room in Android or KMP.
---

# KMP Room Database

Room provides a type-safe abstraction over SQLite for Android, iOS, and Desktop. Use convention plugins, entities with proper annotations, and DAOs with Flow for reactive queries.

## Convention Plugin

Apply `com.yourcompany.convention.room` to your database module:

```gradle
plugins {
    id("com.yourcompany.convention.room")
}
```

Configures Room compiler, generates type-safe code, and ensures platform compatibility.

## Entity Rules

Entities are data classes annotated with `@Entity`:

```kotlin
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val email: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)
```

**Key patterns:**
- Primary key required (`@PrimaryKey`)
- Foreign keys: use `@ForeignKey` with `onDelete = ForeignKey.CASCADE`
- Indices: use `@Index` for query optimization
- ColumnInfo: rename columns without changing property names

## DAO Patterns

DAOs use suspend functions (coroutine-safe) and return `Flow<T>` for reactive queries:

```kotlin
@Dao
interface UserDao {
    @Insert suspend fun insertUser(user: UserEntity)
    @Update suspend fun updateUser(user: UserEntity)
    @Query("SELECT * FROM users WHERE id = :id") 
        suspend fun getUserById(id: String): UserEntity?
    @Query("SELECT * FROM users") 
        fun getAllUsers(): Flow<List<UserEntity>>
}
```

**Reactive queries always return `Flow`** — collect in ViewModels with `.stateIn()` for UI state.

## Database Factory

Platform-specific factory creates the database instance:

```kotlin
expect class DatabaseFactory {
    suspend fun createDatabase(): AppDatabase
}
```

Each platform (Android/iOS/Desktop) has its own `actual` implementation using different file paths and drivers.

## Error Handling

Wrap DAO calls in `safeDatabaseUpdate()` helper (from `core/data/util/`) to convert exceptions into `Result<T, DataError.Local>`.

## See Also

- **Entity templates:** `kmp-room-database/examples/entity-templates.md` — simple, foreign key, cross-ref, complex DAO patterns
- **Database factory:** `kmp-room-database/examples/database-factory.md` — Android/iOS/Desktop implementations, entity-to-domain mappers
- **kmp-feature-module** — Structuring database modules as part of feature architecture
- **kmp-error-handling** — Error handling in database operations with Result type
- **kmp-data-encryption** — Encrypting sensitive data at rest in Room
