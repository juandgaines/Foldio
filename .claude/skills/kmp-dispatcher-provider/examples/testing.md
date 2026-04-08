# Testing with DispatcherProvider

## Test Setup

Use `TestDispatcherProvider` so all coroutines run synchronously — no timing issues, no threading surprises.

```kotlin
class MyServiceTest {
    private val testDispatchers = TestDispatcherProvider()
    private val mockHttpClient = mockk<HttpClient>()

    private val service = KtorMyService(
        httpClient = mockHttpClient,
        dispatchers = testDispatchers
    )
}
```

## Service Tests

```kotlin
class KtorChatServiceTest {

    private val testDispatchers = TestDispatcherProvider()
    private val mockHttpClient = mockk<HttpClient>()

    private val service = KtorChatService(
        httpClient = mockHttpClient,
        dispatchers = testDispatchers
    )

    @Test
    fun `getChats returns success when API responds`() = runTest(testDispatchers.testDispatcher) {
        // Arrange
        val mockChats = listOf(
            ChatDto(id = "1", name = "Chat 1", lastMessage = null),
            ChatDto(id = "2", name = "Chat 2", lastMessage = null)
        )
        coEvery { mockHttpClient.get<List<ChatDto>>("/chats") } returns Result.Success(mockChats)

        // Act
        val result = service.getChats()

        // Assert
        assertIs<Result.Success<List<Chat>>>(result)
        assertEquals(2, result.data.size)
    }

    @Test
    fun `getChats returns failure when API fails`() = runTest(testDispatchers.testDispatcher) {
        coEvery { 
            mockHttpClient.get<List<ChatDto>>("/chats") 
        } returns Result.Failure(DataError.Remote.NO_INTERNET)

        val result = service.getChats()

        assertIs<Result.Failure<List<Chat>>>(result)
        assertEquals(DataError.Remote.NO_INTERNET, result.error)
    }
}
```

## Crypto Provider Tests

```kotlin
class CryptoProviderTest {

    private val testDispatchers = TestDispatcherProvider()
    private val cryptoProvider = AndroidCryptoProvider(testDispatchers)

    @Test
    fun `encrypt returns ciphertext`() = runTest(testDispatchers.testDispatcher) {
        val plaintext = "sensitive data".toByteArray()
        val result = cryptoProvider.encrypt(plaintext, "my-secret-key")

        assertIs<Result.Success<ByteArray>>(result)
        assertNotEquals(plaintext, result.data)
    }

    @Test
    fun `decrypt reverses encryption`() = runTest(testDispatchers.testDispatcher) {
        val plaintext = "sensitive data".toByteArray()
        val key = "my-secret-key"

        val encryptResult = cryptoProvider.encrypt(plaintext, key)
        assertIs<Result.Success<ByteArray>>(encryptResult)

        val decryptResult = cryptoProvider.decrypt(encryptResult.data, key)
        assertIs<Result.Success<ByteArray>>(decryptResult)
        assertEquals(plaintext.decodeToString(), decryptResult.data.decodeToString())
    }
}
```

## Override Dispatcher for Specific Tests

Use `StandardTestDispatcher` when you need control over timing (delays, cancellation):

```kotlin
@Test
fun `handles dispatcher switching`() {
    val customDispatcher = StandardTestDispatcher(TestCoroutineScheduler())
    val testDispatchers = TestDispatcherProvider(customDispatcher)
    
    val service = KtorMyService(mockHttpClient, testDispatchers)
    
    runTest(customDispatcher) {
        // Can use advanceUntilIdle(), advanceTimeBy(), etc.
    }
}
```

## Key Testing Rules

1. Always pass `testDispatchers.testDispatcher` to `runTest()`
2. Use `UnconfinedTestDispatcher()` (default) for most tests — runs work immediately
3. Use `StandardTestDispatcher()` only when testing delays or cancellation
4. Create `TestDispatcherProvider` once per test class, reuse across test methods
