# Main-Safety — withContext Patterns

Main-safety means a function can be called from the main thread without blocking. Any function that does I/O, file access, crypto, or heavy computation must use `withContext` to move work off the main thread.

## Dispatcher Selection

| Dispatcher | Use for | Examples |
|---|---|---|
| `dispatchers.io` | Blocking I/O, network, disk, database | File reads, HTTP calls, Room queries |
| `dispatchers.default` | CPU-intensive computation | Crypto, JSON parsing, image processing, sorting large lists |
| `dispatchers.main` | UI updates (rarely needed explicitly) | Already the default in viewModelScope |

> Always inject dispatchers via `DispatcherProvider` — see **kmp-dispatcher-provider** skill.

---

## Pattern 1: Wrapping Blocking I/O

Convert a blocking function to a main-safe suspend function:

```kotlin
// ❌ WRONG — blocks the calling thread (may be Main)
fun readFile(path: String): ByteArray {
    return File(path).readBytes()  // Blocking I/O
}

// ✅ CORRECT — offloads to IO dispatcher
class FileReader(
    private val dispatchers: DispatcherProvider
) {
    suspend fun readFile(path: String): ByteArray {
        return withContext(dispatchers.io) {
            File(path).readBytes()
        }
    }
}
```

---

## Pattern 2: Android Content Resolver

Reading from a content URI (e.g., image picker result):

```kotlin
class ContentUriParser(
    private val context: Context,
    private val dispatchers: DispatcherProvider
) {
    suspend fun readUri(uri: Uri): ByteArray? {
        return withContext(dispatchers.io) {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                inputStream.readBytes()
            }
        }
    }
}
```

---

## Pattern 3: CPU-Intensive Work

Use `dispatchers.default` for computation that doesn't block on I/O:

```kotlin
class ImageProcessor(
    private val dispatchers: DispatcherProvider
) {
    suspend fun compressImage(bytes: ByteArray, quality: Int): ByteArray {
        return withContext(dispatchers.default) {
            // CPU-intensive — runs on Default pool (sized to CPU cores)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
            output.toByteArray()
        }
    }
}
```

---

## Pattern 4: Crypto Operations

Encryption/decryption is CPU-bound — use `dispatchers.default`:

```kotlin
class AndroidCryptoProvider(
    private val dispatchers: DispatcherProvider
) : CryptoProvider {

    override suspend fun encrypt(data: ByteArray): ByteArray {
        return withContext(dispatchers.default) {
            cipher.init(Cipher.ENCRYPT_MODE, getKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(data)
            iv + encrypted
        }
    }

    override suspend fun decrypt(data: ByteArray): ByteArray {
        return withContext(dispatchers.default) {
            val iv = data.copyOfRange(0, cipher.blockSize)
            val ciphertext = data.copyOfRange(cipher.blockSize, data.size)
            cipher.init(Cipher.DECRYPT_MODE, getKey(), IvParameterSpec(iv))
            cipher.doFinal(ciphertext)
        }
    }
}
```

---

## Pattern 5: Network Connectivity Check (Desktop)

Blocking socket connection wrapped as main-safe:

```kotlin
class DesktopConnectivityObserver(
    private val dispatchers: DispatcherProvider
) {
    private val connectivityTargets = listOf(
        InetSocketAddress("8.8.8.8", 53),
        InetSocketAddress("1.1.1.1", 53)
    )

    suspend fun isOnline(): Boolean {
        return withContext(dispatchers.io) {
            connectivityTargets.any { target ->
                try {
                    Socket().use {
                        it.soTimeout = 3000
                        it.connect(target)
                        true
                    }
                } catch (_: Exception) {
                    coroutineContext.ensureActive()
                    false
                }
            }
        }
    }
}
```

---

## Pattern 6: Dispatchers.Main.immediate

Use for UI event processing where you want synchronous execution (no frame delay):

```kotlin
// In ObserveAsEvents utility — events fire immediately, no next-frame dispatch
lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
    withContext(Dispatchers.Main.immediate) {
        flow.collect(onEvent)
    }
}
```

`Main.immediate` dispatches synchronously if already on the main thread. Regular `Main` always posts to the next loop iteration.

---

## Pattern 7: Repository with Mixed Dispatchers

A repository that does both I/O and computation:

```kotlin
class FileRepository(
    private val httpClient: HttpClient,
    private val fileDao: FileDao,
    private val dispatchers: DispatcherProvider
) {
    suspend fun downloadAndCache(fileId: String): Result<CachedFile, DataError> {
        // Network call — already main-safe via Ktor (uses its own dispatcher)
        val response = httpClient.get<FileDto>(route = "/files/$fileId")

        return response.map { dto ->
            // CPU work — parse/transform on Default
            val processed = withContext(dispatchers.default) {
                dto.toDomain()
            }

            // Disk write — I/O on IO dispatcher
            withContext(dispatchers.io) {
                fileDao.insert(processed.toEntity())
            }

            processed
        }
    }
}
```

> **Note:** Ktor HTTP calls are already main-safe (Ktor manages its own dispatcher). You don't need `withContext(dispatchers.io)` around httpClient calls. But Room DAO calls and file I/O DO need it.

---

## Key Rules

- ✓ Always use `DispatcherProvider` — never hardcode `Dispatchers.IO`
- ✓ `io` for blocking I/O (files, sockets, database)
- ✓ `default` for CPU work (crypto, parsing, sorting)
- ✓ `Main.immediate` for synchronous UI event dispatch
- ✗ Do NOT wrap Ktor calls in `withContext(io)` — Ktor handles its own threading
- ✗ Do NOT use `io` for CPU work — it has unbounded threads, not optimized for CPU
- ✗ Do NOT use `default` for blocking I/O — it's sized to CPU cores, will starve
