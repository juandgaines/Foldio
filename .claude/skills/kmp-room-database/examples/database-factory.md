# Database Factory & Platform Setup

## Database Class Definition

```kotlin
// chat/database/src/commonMain/kotlin/com/yourcompany/chat/database/AppDatabase.kt

package com.yourcompany.chat.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.yourcompany.chat.database.entity.ChatEntity
import com.yourcompany.chat.database.entity.ChatMessageEntity
import com.yourcompany.chat.database.dao.ChatDao
import com.yourcompany.chat.database.dao.ChatMessageDao

@Database(
    entities = [ChatEntity::class, ChatMessageEntity::class],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun chatMessageDao(): ChatMessageDao
}
```

## DatabaseFactory (expect)

```kotlin
// chat/database/src/commonMain/kotlin/com/yourcompany/chat/database/DatabaseFactory.kt

package com.yourcompany.chat.database

expect class DatabaseFactory {
    suspend fun createDatabase(): AppDatabase
}
```

## DatabaseFactory - Android Implementation

```kotlin
// chat/database/src/androidMain/kotlin/com/yourcompany/chat/database/DatabaseFactory.kt

package com.yourcompany.chat.database

import android.content.Context
import androidx.room.Room
import org.koin.android.ext.koin.androidContext

actual class DatabaseFactory {
    actual suspend fun createDatabase(): AppDatabase {
        val context = androidContext()
        return Room.databaseBuilder(
            context = context,
            klass = AppDatabase::class.java,
            name = "app_database.db"
        )
            .fallbackToDestructiveMigration()
            .build()
    }
}
```

## DatabaseFactory - iOS Implementation

```kotlin
// chat/database/src/iosMain/kotlin/com/yourcompany/chat/database/DatabaseFactory.kt

package com.yourcompany.chat.database

import androidx.room.Room
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

actual class DatabaseFactory {
    actual suspend fun createDatabase(): AppDatabase {
        val dbFilePath = documentDirectory() + "/app_database.db"
        return Room.databaseBuilder<AppDatabase>(
            name = dbFilePath,
            factory = { AppDatabase() }
        )
            .fallbackToDestructiveMigration()
            .build()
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
}
```

## DatabaseFactory - Desktop Implementation

```kotlin
// chat/database/src/desktopMain/kotlin/com/yourcompany/chat/database/DatabaseFactory.kt

package com.yourcompany.chat.database

import androidx.room.Room
import java.io.File

actual class DatabaseFactory {
    actual suspend fun createDatabase(): AppDatabase {
        val dbPath = appDataDirectory().resolve("app_database.db")
        return Room.databaseBuilder<AppDatabase>(
            name = dbPath.absolutePath,
            factory = { AppDatabase() }
        )
            .fallbackToDestructiveMigration()
            .build()
    }

    private fun appDataDirectory(): File {
        val osName = System.getProperty("os.name").lowercase()
        val appDataDir = when {
            osName.contains("win") -> 
                File(System.getenv("APPDATA")).resolve("YourCompanyApp")
            osName.contains("mac") -> 
                File(System.getProperty("user.home")).resolve("Library/Application Support/YourCompanyApp")
            else -> 
                File(System.getProperty("user.home")).resolve(".local/share/yourcompanyapp")
        }
        appDataDir.mkdirs()
        return appDataDir
    }
}
```

## Entity-to-Domain Mappers

```kotlin
// chat/database/src/commonMain/kotlin/com/yourcompany/chat/database/mapper/ChatEntityMapper.kt

package com.yourcompany.chat.database.mapper

import com.yourcompany.chat.database.entity.ChatEntity
import com.yourcompany.chat.database.entity.ChatMessageEntity
import com.yourcompany.chat.domain.Chat
import com.yourcompany.chat.domain.ChatMessage

fun ChatEntity.toDomain(): Chat {
    return Chat(
        id = id,
        name = name,
        description = description,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

fun Chat.toEntity(): ChatEntity {
    return ChatEntity(
        id = id,
        name = name,
        description = description,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

fun ChatMessageEntity.toDomain(): ChatMessage {
    return ChatMessage(
        id = id,
        chatId = chatId,
        senderId = senderId,
        content = content,
        createdAt = createdAt,
        isRead = isRead
    )
}

fun ChatMessage.toEntity(): ChatMessageEntity {
    return ChatMessageEntity(
        id = id,
        chatId = chatId,
        senderId = senderId,
        content = content,
        createdAt = createdAt,
        isRead = isRead
    )
}
```

## Safe Database Update Helper

```kotlin
// core/data/src/commonMain/kotlin/com/yourcompany/core/data/util/SafeDatabaseCall.kt

package com.yourcompany.core.data.util

import com.yourcompany.core.domain.util.DataError
import com.yourcompany.core.domain.util.Result

suspend inline fun <T> safeDatabaseCall(
    call: suspend () -> T
): Result<T, DataError.Local> {
    return try {
        Result.Success(call())
    } catch (e: Exception) {
        e.printStackTrace()
        Result.Failure(
            when {
                e.message?.contains("disk", ignoreCase = true) == true ->
                    DataError.Local.DISK_FULL
                e.message?.contains("constraint", ignoreCase = true) == true ->
                    DataError.Local.CONFLICT
                else ->
                    DataError.Local.UNKNOWN
            }
        )
    }
}
```

## Using in a Repository

```kotlin
// chat/data/src/commonMain/kotlin/com/yourcompany/chat/data/repository/ChatRepositoryImpl.kt

package com.yourcompany.chat.data.repository

import kotlinx.coroutines.flow.map
import com.yourcompany.chat.database.dao.ChatMessageDao
import com.yourcompany.chat.database.mapper.toDomain
import com.yourcompany.chat.domain.ChatMessage
import com.yourcompany.chat.domain.ChatRepository
import com.yourcompany.core.domain.util.Result
import com.yourcompany.core.domain.util.DataError
import com.yourcompany.core.data.util.safeDatabaseCall

class ChatRepositoryImpl(
    private val chatMessageDao: ChatMessageDao
) : ChatRepository {

    override fun getMessages(chatId: String) = 
        chatMessageDao.getMessagesByChatId(chatId)
            .map { entities -> entities.map { it.toDomain() } }

    override suspend fun insertMessage(message: ChatMessage): Result<Unit, DataError.Local> {
        return safeDatabaseCall {
            chatMessageDao.insertMessage(message.toEntity())
        }
    }

    override suspend fun markAsRead(chatId: String, userId: String): Result<Unit, DataError.Local> {
        return safeDatabaseCall {
            chatMessageDao.markMessagesAsRead(chatId, userId)
        }
    }
}
```
