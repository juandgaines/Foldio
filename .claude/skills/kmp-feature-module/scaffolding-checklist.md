# Feature Module Scaffolding Checklist

## Multi-Module Projects

1. **Choose your feature name** (e.g., `chat`, `auth`, `user-profile`)
2. **Create directory structure**: `<name>/domain/`, `<name>/data/`, `<name>/presentation/`, `<name>/database/` (as needed)
3. **Create build.gradle.kts** for each layer with correct convention plugins
4. **Register modules** in `settings.gradle.kts`
5. **Set up package structure** inside each layer (see examples/multi-module.md)
6. **Create domain interfaces** and models
7. **Create data layer** with DTOs, mappers, service implementations
8. **Add Room entities and DAOs** to the shared database (if needed)
9. **Create presentation screens** with ViewModel, State, Action, Event
10. **Create Koin modules** for DI — one per layer (domain usually empty, data and presentation need them)
11. **Wire into initKoin.kt** in the main app module
12. **Add navigation routes** (if presentation layer) in a `navigation/` package
13. **Wire into NavigationRoot.kt** in the main app

## Single-Module Projects

1. **Choose your feature name** (e.g., `chat`, `auth`)
2. **Create package structure** inside a single module: `com/yourcompany/chat/domain/`, `com/yourcompany/chat/data/`, etc.
3. **Set up build.gradle.kts** with all required dependencies (see examples/single-module.md)
4. **Create domain interfaces** and models
5. **Create data layer** with DTOs, mappers, service implementations
6. **Add Room entities and DAOs** to AppDatabase (if needed)
7. **Create presentation screens** with ViewModel, State, Action, Event
8. **Register everything in a single Koin module** (e.g., `AppModule`)
9. **Add navigation routes** in a `navigation/` package
10. **Wire into NavigationRoot.kt** or your main app entry point

## Database Integration

### Multi-Module: Shared Database Pattern

The database module (usually `core:database`) contains:
- ONE `AppDatabase` class with all Room entities from all features
- Each feature's entities and DAOs defined in the feature's `database/` module
- Feature entities imported into the shared `AppDatabase`

Example:
```kotlin
// core:database/AppDatabase.kt
@Database(
    entities = [
        ChatEntity::class, ChatMessageEntity::class,  // from feature:chat:database
        UserEntity::class, UserProfileEntity::class,  // from feature:user:database
    ],
    version = 1
)
abstract class AppDatabase: RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun messageDao(): ChatMessageDao
    abstract fun userDao(): UserDao
}
```

### Single-Module: Consolidated Database

All entities and DAOs in one location:
```
database/
  entities/
    ChatEntity.kt, ChatMessageEntity.kt
    UserEntity.kt, UserProfileEntity.kt
  dao/
    ChatDao.kt, UserDao.kt
  AppDatabase.kt
```
