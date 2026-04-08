# Room Entity & DAO Templates

## Simple Entity

```kotlin
// user/database/src/commonMain/kotlin/com/yourcompany/user/database/entity/UserEntity.kt

package com.yourcompany.user.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val email: String,
    @ColumnInfo(name = "profile_picture_url") val profilePictureUrl: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val isOnline: Boolean = false
)
```

## Entity with Foreign Key

```kotlin
// chat/database/src/commonMain/kotlin/com/yourcompany/chat/database/entity/ChatMessageEntity.kt

package com.yourcompany.chat.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.ColumnInfo

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chat_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("chat_id"),
        Index("created_at")
    ]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "chat_id") val chatId: String,
    @ColumnInfo(name = "sender_id") val senderId: String,
    val content: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val isRead: Boolean = false
)
```

## Cross-Reference Entity (Many-to-Many)

```kotlin
// user/database/src/commonMain/kotlin/com/yourcompany/user/database/entity/ChatMemberEntity.kt

package com.yourcompany.user.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "chat_members",
    primaryKeys = ["chat_id", "user_id"],
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chat_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("chat_id"),
        Index("user_id")
    ]
)
data class ChatMemberEntity(
    val chatId: String,
    val userId: String,
    val joinedAt: Long
)
```

## Simple DAO

```kotlin
// user/database/src/commonMain/kotlin/com/yourcompany/user/database/dao/UserDao.kt

package com.yourcompany.user.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Update
import androidx.room.Delete
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import com.yourcompany.user.database.entity.UserEntity

@Dao
interface UserDao {
    @Insert
    suspend fun insertUser(user: UserEntity)

    @Update
    suspend fun updateUser(user: UserEntity)

    @Delete
    suspend fun deleteUser(user: UserEntity)

    @Query("SELECT * FROM users WHERE id = :userId")
    suspend fun getUserById(userId: String): UserEntity?

    @Query("SELECT * FROM users ORDER BY name ASC")
    fun getAllUsers(): Flow<List<UserEntity>>

    @Query("DELETE FROM users WHERE id = :userId")
    suspend fun deleteUserById(userId: String)
}
```

## Complex DAO with Flow Queries

```kotlin
// chat/database/src/commonMain/kotlin/com/yourcompany/chat/database/dao/ChatMessageDao.kt

package com.yourcompany.chat.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Delete
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow
import com.yourcompany.chat.database.entity.ChatMessageEntity

@Dao
interface ChatMessageDao {
    @Insert
    suspend fun insertMessage(message: ChatMessageEntity)

    @Insert
    suspend fun insertMessages(messages: List<ChatMessageEntity>)

    @Delete
    suspend fun deleteMessage(message: ChatMessageEntity)

    @Query("""
        SELECT * FROM chat_messages 
        WHERE chat_id = :chatId 
        ORDER BY created_at DESC 
        LIMIT :limit OFFSET :offset
    """)
    fun getMessagesByChatId(
        chatId: String,
        limit: Int = 50,
        offset: Int = 0
    ): Flow<List<ChatMessageEntity>>

    @Query("""
        SELECT * FROM chat_messages 
        WHERE id = :messageId
    """)
    suspend fun getMessageById(messageId: String): ChatMessageEntity?

    @Query("""
        UPDATE chat_messages 
        SET is_read = 1 
        WHERE chat_id = :chatId AND sender_id != :currentUserId
    """)
    suspend fun markMessagesAsRead(chatId: String, currentUserId: String)

    @Query("""
        SELECT COUNT(*) FROM chat_messages 
        WHERE chat_id = :chatId AND is_read = 0
    """)
    fun getUnreadCount(chatId: String): Flow<Int>

    @Query("DELETE FROM chat_messages WHERE chat_id = :chatId")
    suspend fun deleteMessagesByChat(chatId: String)
}
```

## DAO with JOIN

```kotlin
// chat/database/src/commonMain/kotlin/com/yourcompany/chat/database/dao/ChatDetailDao.kt

package com.yourcompany.chat.database.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class ChatDetailWithMessages(
    val chatId: String,
    val chatName: String,
    val lastMessageTime: Long,
    val messageCount: Int
)

@Dao
interface ChatDetailDao {
    @Query("""
        SELECT 
            c.id as chatId,
            c.name as chatName,
            MAX(m.created_at) as lastMessageTime,
            COUNT(m.id) as messageCount
        FROM chats c
        LEFT JOIN chat_messages m ON c.id = m.chat_id
        GROUP BY c.id
        ORDER BY lastMessageTime DESC
    """)
    fun getChatDetails(): Flow<List<ChatDetailWithMessages>>

    @Query("""
        SELECT m.* FROM chat_messages m
        INNER JOIN chat_members cm ON m.chat_id = cm.chat_id
        WHERE cm.user_id = :userId AND m.is_read = 0
        ORDER BY m.created_at DESC
    """)
    fun getUnreadMessagesForUser(userId: String): Flow<List<ChatMessageEntity>>
}
```

## Batch Operations

```kotlin
@Dao
interface BatchChatMessageDao {
    @Insert
    suspend fun insertMessages(messages: List<ChatMessageEntity>)

    @Query("""
        UPDATE chat_messages 
        SET is_read = 1 
        WHERE id IN (:messageIds)
    """)
    suspend fun markAsRead(messageIds: List<String>)

    @Query("""
        DELETE FROM chat_messages 
        WHERE created_at < :timestamp
    """)
    suspend fun deleteOlderThan(timestamp: Long)

    @Query("""
        SELECT * FROM chat_messages 
        WHERE chat_id IN (:chatIds)
        ORDER BY created_at DESC
    """)
    fun getMessagesForChats(chatIds: List<String>): Flow<List<ChatMessageEntity>>
}
```
