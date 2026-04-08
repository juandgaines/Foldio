# SSE Client Template Code

Complete implementations of an SSE client using both Ktor's SSE plugin (primary) and manual event parsing (fallback), with reconnection, network awareness, and database persistence.

## Part A: Ktor SSE Plugin Setup

### 1. HttpClient Configuration

```kotlin
// core/data/src/commonMain/kotlin/com/plcoding/core/data/http/HttpClientFactory.kt
package com.plcoding.core.data.http

import io.ktor.client.*
import io.ktor.client.plugins.sse.*
import io.ktor.client.engine.*
import io.ktor.http.*

fun createHttpClient(engine: HttpClientEngine): HttpClient {
    return HttpClient(engine) {
        install(SSE)  // Built-in SSE plugin (Ktor 3.0+)

        // Optional: customize keepalive timeout
        // plugin<SSE>.pingInterval = 30.seconds
    }
}
```

Ensure `libs.versions.toml` includes:
```toml
[versions]
ktor = "3.0.0"

[libraries]
ktor-client-sse = { module = "io.ktor:ktor-client-sse", version.ref = "ktor" }
```

And declare in your module's `build.gradle.kts`:
```gradle
dependencies {
    implementation(libs.ktor.client.sse)
}
```

### 2. Ktor SSE Event Structure

The plugin provides:
```kotlin
data class ServerSentEvent(
    val id: String?,           // Event ID for reconnection
    val event: String?,        // Event type
    val data: String?,         // Event payload
    val retry: Long?,          // Retry interval (milliseconds)
    val comment: String?       // Server comments (keepalive)
)
```

---

## Part B: Using Ktor SSE Plugin with Database Sync

### 1. Event Types (Domain)

```kotlin
// sync/domain/SyncEvent.kt
package com.plcoding.sync.domain

import kotlinx.serialization.Serializable

sealed interface SyncEvent {
    data class DataUpdate(
        val id: String,
        val data: String,
        val version: Long
    ) : SyncEvent

    data class Deletion(val id: String) : SyncEvent

    data class SyncComplete(val cursorId: String) : SyncEvent

    data class KeepAlive : SyncEvent
}

enum class SyncStatus {
    IDLE, SYNCING, SYNCED, ERROR
}

// Parse custom JSON payload from SSE data field
fun parseUpdateEvent(jsonData: String): SyncEvent.DataUpdate? = try {
    val json = Json.parseToJsonElement(jsonData).jsonObject
    SyncEvent.DataUpdate(
        id = json["id"]?.jsonPrimitive?.content ?: return null,
        data = json["data"]?.jsonPrimitive?.content ?: return null,
        version = json["version"]?.jsonPrimitive?.long ?: 0L
    )
} catch (e: Exception) {
    null
}

fun parseSyncEvent(eventType: String?, data: String?): SyncEvent? {
    if (data == null) return null

    return when (eventType) {
        "update" -> parseUpdateEvent(data)
        "delete" -> {
            val json = Json.parseToJsonElement(data).jsonObject
            val id = json["id"]?.jsonPrimitive?.content ?: return null
            SyncEvent.Deletion(id)
        }
        "complete" -> {
            val json = Json.parseToJsonElement(data).jsonObject
            val cursorId = json["cursorId"]?.jsonPrimitive?.content ?: return null
            SyncEvent.SyncComplete(cursorId)
        }
        else -> null
    }
}
```

### 2. Sync Service Interface

```kotlin
// sync/domain/SyncService.kt
package com.plcoding.sync.domain

import kotlinx.coroutines.flow.Flow

interface SyncService {
    fun startSync(token: String): Flow<SyncEvent>
    fun syncStatus(): Flow<SyncStatus>
    suspend fun stopSync()
}
```

### 3. Ktor-based SSE Connector

```kotlin
// sync/data/sse/SseConnector.kt
package com.plcoding.sync.data.sse

import io.ktor.client.*
import io.ktor.client.plugins.sse.*
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.coroutines.flow.*
import com.plcoding.sync.domain.SyncEvent
import com.plcoding.sync.domain.parseSyncEvent

class SseConnector(
    private val httpClient: HttpClient,
    private val serverUrl: String
) {
    fun connect(token: String, lastEventId: String? = null): Flow<SyncEvent> = flow {
        httpClient.sse(
            urlString = "$serverUrl/sync/events",
            request = {
                header("Authorization", "Bearer $token")
                if (lastEventId != null) {
                    header("Last-Event-ID", lastEventId)
                }
            }
        ) {
            incoming.collect { event ->
                // Handle server comments as keepalive
                if (event.comment != null) {
                    emit(SyncEvent.KeepAlive)
                    return@collect
                }

                // Parse event based on type field
                val syncEvent = parseSyncEvent(event.event, event.data)
                if (syncEvent != null) {
                    emit(syncEvent)
                }
            }
        }
    }
}
```

### 4. Sync Client (Repository) with Database Writes

```kotlin
// sync/data/sse/SyncClient.kt
package com.plcoding.sync.data.sse

import com.plcoding.sync.domain.SyncEvent
import com.plcoding.sync.domain.SyncStatus
import com.plcoding.sync.database.SyncDao
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class SyncClient(
    private val connector: SseConnector,
    private val reconnectionManager: SseReconnectionManager,
    private val syncDao: SyncDao
) {
    private var collectionJob: Job? = null

    fun startSync(scope: CoroutineScope, token: String) {
        collectionJob = scope.launch {
            reconnectionManager.connect(this, token)
                .collect { event ->
                    // Process on IO dispatcher to avoid blocking event flow
                    withContext(Dispatchers.Default) {
                        when (event) {
                            is SyncEvent.DataUpdate -> {
                                syncDao.upsertData(
                                    id = event.id,
                                    data = event.data,
                                    version = event.version,
                                    lastSyncedAt = System.currentTimeMillis()
                                )
                            }
                            is SyncEvent.Deletion -> {
                                syncDao.deleteData(event.id)
                            }
                            is SyncEvent.SyncComplete -> {
                                syncDao.updateSyncCursor(event.cursorId)
                                // Update status after sync completes
                                reconnectionManager.markSyncComplete()
                            }
                            is SyncEvent.KeepAlive -> {
                                // No action needed
                            }
                        }
                    }
                }
        }
    }

    fun stopSync() {
        collectionJob?.cancel()
    }

    fun syncStatus(): Flow<SyncStatus> = reconnectionManager.syncStatus
}
```

---

## Part C: Reconnection Management with Network Awareness

```kotlin
// sync/data/sse/SseReconnectionManager.kt
package com.plcoding.sync.data.sse

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import com.plcoding.core.data.networkMonitor.NetworkMonitor
import com.plcoding.sync.domain.SyncEvent
import com.plcoding.sync.domain.SyncStatus
import kotlin.math.pow

enum class SSEConnectionState {
    IDLE, CONNECTING, ACTIVE, DISCONNECTED, CLOSED
}

class SseReconnectionManager(
    private val connector: SseConnector,
    private val networkMonitor: NetworkMonitor
) {
    private val _connectionState = MutableStateFlow(SSEConnectionState.IDLE)
    val connectionState: StateFlow<SSEConnectionState> = _connectionState.asStateFlow()

    private val _syncStatus = MutableStateFlow(SyncStatus.IDLE)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private var reconnectAttempt = 0
    private var lastEventId: String? = null

    fun connect(scope: CoroutineScope, token: String): Flow<SyncEvent> {
        return networkMonitor.isOnline
            .distinctUntilChanged()
            .flatMapLatest { isOnline ->
                if (isOnline) connectionFlow(scope, token)
                else emptyFlow()
            }
    }

    private fun connectionFlow(scope: CoroutineScope, token: String): Flow<SyncEvent> = flow {
        while (scope.isActive) {
            try {
                _connectionState.value = SSEConnectionState.CONNECTING
                _syncStatus.value = SyncStatus.SYNCING

                // Connect with Last-Event-ID for resumption
                connector.connect(token, lastEventId)
                    .collect { event ->
                        when (event) {
                            is SyncEvent.KeepAlive -> {
                                // Ignore keepalive, but mark connection as active
                                _connectionState.value = SSEConnectionState.ACTIVE
                            }
                            is SyncEvent.DataUpdate -> {
                                lastEventId = event.id  // Track for reconnect
                                _connectionState.value = SSEConnectionState.ACTIVE
                                reconnectAttempt = 0    // Reset backoff on success
                                emit(event)
                            }
                            is SyncEvent.SyncComplete -> {
                                lastEventId = event.cursorId
                                _syncStatus.value = SyncStatus.SYNCED
                                _connectionState.value = SSEConnectionState.ACTIVE
                                emit(event)
                            }
                            is SyncEvent.Deletion -> {
                                _connectionState.value = SSEConnectionState.ACTIVE
                                reconnectAttempt = 0
                                emit(event)
                            }
                        }
                    }
            } catch (e: CancellationException) {
                _connectionState.value = SSEConnectionState.CLOSED
                throw e
            } catch (e: Exception) {
                _connectionState.value = SSEConnectionState.DISCONNECTED
                _syncStatus.value = SyncStatus.ERROR

                // Exponential backoff: 1s, 2s, 4s, 8s, ..., max 32s
                val delayMs = exponentialBackoff(reconnectAttempt++)
                delay(delayMs)
            }
        }
    }

    private fun exponentialBackoff(attempt: Int): Long {
        val delaySeconds = minOf(2f.pow(attempt.toFloat()).toLong(), 32L)
        return delaySeconds * 1000L
    }

    fun markSyncComplete() {
        _syncStatus.value = SyncStatus.SYNCED
    }

    suspend fun close() {
        _connectionState.value = SSEConnectionState.CLOSED
    }
}
```

---

## Part D: Manual SSE Parsing (Fallback)

Use this approach only if the Ktor SSE plugin doesn't fit your use case (e.g., custom event formats, non-standard streaming).

### 1. Manual Event Parser

```kotlin
// sync/data/sse/SseParser.kt
package com.plcoding.sync.data.sse

import io.ktor.utils.io.*
import com.plcoding.sync.domain.SyncEvent

/**
 * Manually parse SSE format from a ByteReadChannel.
 *
 * SSE format:
 * field: value
 * field: value
 *
 * (blank line = end of event)
 */
suspend fun parseSSEStream(
    channel: ByteReadChannel,
    onEvent: (event: SyncEvent) -> Unit,
    onKeepAlive: () -> Unit
) {
    val lineBuilder = StringBuilder()
    var eventData = StringBuilder()
    var eventId: String? = null
    var eventType: String? = null

    while (!channel.isClosedForRead) {
        val byte = try {
            channel.readByte()
        } catch (e: Exception) {
            break
        }

        when {
            byte.toInt() == 10 -> {  // \n
                val line = lineBuilder.toString().trim()
                lineBuilder.clear()

                when {
                    line.isEmpty() -> {
                        // Double newline = end of event
                        val data = eventData.toString().trim()
                        if (data.isNotEmpty() && eventType != null) {
                            val parsedEvent = parseSyncEvent(eventType, data)
                            if (parsedEvent != null) {
                                onEvent(parsedEvent)
                            }
                        }
                        eventData = StringBuilder()
                        eventId = null
                        eventType = null
                    }
                    line.startsWith(":") -> {
                        // Comment/keepalive
                        onKeepAlive()
                    }
                    else -> {
                        // Parse field: value
                        val colonIdx = line.indexOf(':')
                        if (colonIdx >= 0) {
                            val field = line.substring(0, colonIdx)
                            val value = line.substring(colonIdx + 1).trimStart()

                            when (field) {
                                "id" -> eventId = value
                                "event" -> eventType = value
                                "data" -> eventData.append(value).append("\n")
                                "retry" -> {
                                    // Retry interval (can implement custom handling)
                                }
                            }
                        }
                    }
                }
            }
            byte.toInt() == 13 -> {  // \r
                // Ignore CR, next LF will trigger line processing
            }
            else -> {
                lineBuilder.append(byte.toChar())
            }
        }
    }
}
```

### 2. Manual SSE Connector (Low-Level)

```kotlin
// sync/data/sse/SseConnectorManual.kt (alternative implementation)
package com.plcoding.sync.data.sse

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.awaitClose
import com.plcoding.sync.domain.SyncEvent

class SseConnectorManual(
    private val httpClient: HttpClient,
    private val serverUrl: String
) {
    fun connect(token: String, lastEventId: String? = null): Flow<SyncEvent> = callbackFlow {
        try {
            val response = httpClient.get("$serverUrl/sync/events") {
                header("Authorization", "Bearer $token")
                if (lastEventId != null) {
                    header("Last-Event-ID", lastEventId)
                }
            }

            parseSSEStream(
                channel = response.bodyAsChannel(),
                onEvent = { event -> trySend(event) },
                onKeepAlive = { trySend(SyncEvent.KeepAlive) }
            )
        } catch (e: Exception) {
            // Signal error to reconnection manager
            close(e)
        }

        awaitClose { /* Ktor auto-closes */ }
    }
}
```

---

## Part E: Koin Wiring

### 1. Data Layer DI

```kotlin
// sync/data/di/SyncDataModule.kt
package com.plcoding.sync.data.di

import com.plcoding.sync.data.sse.*
import com.plcoding.sync.domain.SyncService
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val syncDataModule = module {
    // Ktor SSE (primary)
    singleOf(::SseConnector)
    singleOf(::SseReconnectionManager)
    singleOf(::SyncClient)

    // Implement SyncService interface
    single<SyncService> {
        object : SyncService {
            override fun startSync(token: String) = get<SyncClient>().let { client ->
                // Start sync in background
                Unit
            }
            override fun syncStatus() = get<SyncClient>().syncStatus()
            override suspend fun stopSync() = get<SyncClient>().stopSync()
        }
    }
}
```

### 2. Presentation Layer (ViewModel)

```kotlin
// sync/presentation/AppViewModel.kt
package com.plcoding.sync.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import com.plcoding.sync.data.sse.SyncClient
import com.plcoding.sync.domain.SyncStatus
import com.plcoding.auth.domain.AuthService

class AppViewModel(
    private val syncClient: SyncClient,
    private val authService: AuthService
) : ViewModel() {
    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.IDLE)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    init {
        viewModelScope.launch {
            authService.currentUser.collect { user ->
                if (user != null) {
                    // Start sync when authenticated
                    syncClient.startSync(viewModelScope, user.token)

                    // Observe status changes
                    syncClient.syncStatus().collect { status ->
                        _syncStatus.value = status
                    }
                } else {
                    syncClient.stopSync()
                    _syncStatus.value = SyncStatus.IDLE
                }
            }
        }
    }
}
```

### 3. Root Composition

```kotlin
// composeApp/presentation/AppState.kt
package com.plcoding.app.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import com.plcoding.sync.domain.SyncStatus

@Composable
fun AppRoot(viewModel: AppViewModel) {
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()

    when (syncStatus) {
        SyncStatus.IDLE -> { /* Show loading */ }
        SyncStatus.SYNCING -> { /* Show sync indicator */ }
        SyncStatus.SYNCED -> { /* Show content */ }
        SyncStatus.ERROR -> { /* Show error */ }
    }
}
```

---

## Recommended Patterns

### Pattern Selection

| Scenario | Approach |
|----------|----------|
| Standard SSE endpoint, simple JSON events | **Ktor SSE Plugin** |
| Need automatic Last-Event-ID tracking | **Ktor SSE Plugin** |
| Custom event format, non-standard streaming | **Manual parsing** |
| Legacy server with quirky SSE format | **Manual parsing** |
| High-frequency events, low latency critical | **Ktor SSE Plugin** |

### Database Consistency

Always write events atomically:

```kotlin
// Good: single transaction
syncDao.upsertData(id, data, version, timestamp)

// Avoid: multiple separate writes
syncDao.insertData(id, data)
syncDao.updateVersion(id, version)
```

### Network Resilience

The `SseReconnectionManager` provides:
- Automatic reconnection with exponential backoff
- Network state awareness (pause when offline, resume when online)
- Last-Event-ID tracking to resume from last processed event
- No data loss on transient network failures
