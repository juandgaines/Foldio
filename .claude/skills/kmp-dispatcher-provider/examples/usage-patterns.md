# Dispatcher Usage Patterns

## Pattern 1: I/O Work — Services (Network Calls)

```kotlin
class KtorChatService(
    private val httpClient: HttpClient,
    private val dispatchers: DispatcherProvider
) : ChatService {

    override suspend fun getChats(): Result<List<Chat>, DataError.Remote> {
        return withContext(dispatchers.io) {
            httpClient.get<List<ChatDto>>("/chats")
                .map { chats -> chats.map { it.toDomain() } }
        }
    }

    override suspend fun sendMessage(
        chatId: String,
        content: String
    ): Result<ChatMessage, DataError.Remote> {
        return withContext(dispatchers.io) {
            val request = SendMessageRequestDto(content = content)
            httpClient.post<SendMessageRequestDto, ChatMessageDto>(
                route = "/chats/$chatId/messages",
                body = request
            ).map { it.toDomain() }
        }
    }
}
```

## Pattern 2: I/O Work — Repositories with Database

```kotlin
class ChatRepository(
    private val chatService: ChatService,
    private val chatDao: ChatDao,
    private val dispatchers: DispatcherProvider
) : ChatRepository {

    override suspend fun getChat(chatId: String): Result<Chat, DataError> {
        return withContext(dispatchers.io) {
            // Try local database first
            chatDao.getChatById(chatId)?.let { entity ->
                return@withContext Result.Success(entity.toDomain())
            }

            // Fall back to remote API
            when (val result = chatService.getChat(chatId)) {
                is Result.Success -> {
                    chatDao.insertChat(result.data.toEntity())
                    Result.Success(result.data)
                }
                is Result.Failure -> Result.Failure(result.error)
            }
        }
    }

    override fun observeChats(): Flow<List<Chat>> {
        return chatDao.observeAllChats()
            .flowOn(dispatchers.io)
            .map { entities -> entities.map { it.toDomain() } }
    }
}
```

## Pattern 3: CPU-Intensive Work (Encryption)

```kotlin
class AndroidCryptoProvider(
    private val dispatchers: DispatcherProvider
) : CryptoProvider {

    override suspend fun encrypt(
        data: ByteArray,
        key: String
    ): Result<ByteArray, CryptoError> {
        return withContext(dispatchers.default) {
            try {
                val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, generateKey(key))
                Result.Success(cipher.doFinal(data))
            } catch (e: Exception) {
                Result.Failure(CryptoError.EncryptionFailed(e.message))
            }
        }
    }

    override suspend fun decrypt(
        data: ByteArray,
        key: String
    ): Result<ByteArray, CryptoError> {
        return withContext(dispatchers.default) {
            try {
                val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(javax.crypto.Cipher.DECRYPT_MODE, generateKey(key))
                Result.Success(cipher.doFinal(data))
            } catch (e: Exception) {
                Result.Failure(CryptoError.DecryptionFailed(e.message))
            }
        }
    }
}
```

## Main-Safety Pattern

When any function might do I/O or long-running work, always wrap with the appropriate dispatcher:

```kotlin
// Main-safe — I/O happens on io dispatcher
suspend fun processData(data: String): Result<ProcessedData, DataError.Local> {
    return withContext(dispatchers.io) {
        val file = File(data)
        // Heavy file operations here
        Result.Success(ProcessedData(...))
    }
}

// NOT main-safe — blocks main thread
suspend fun processData(data: String): Result<ProcessedData, DataError.Local> {
    val file = File(data)  // Blocks main thread!
    return Result.Success(ProcessedData(...))
}
```
