# Upload Progress via SSE

Complete integration pattern: background task schedules a chunked upload, server processes the file, SSE reports processing progress, and the ViewModel merges local + server status into unified UI state.

## Architecture Overview

```
Background Task (starts upload)
  -> Chunked Upload (sends file chunks)
    -> Server processes file
      -> SSE reports processing progress
        -> ViewModel merges local + server status
```

**Flow:**

1. User triggers upload from the UI
2. `BackgroundTaskScheduler` schedules the upload (survives backgrounding)
3. `UploadManager` splits the file into chunks and uploads them
4. Client observes local upload progress via `BackgroundTaskStatus.Running(progress)`
5. Once all chunks are uploaded, the server begins processing (transcoding, indexing, etc.)
6. Client subscribes to an SSE endpoint to receive server-side processing updates
7. ViewModel merges both progress streams into a single `UploadScreenState`

## Server Processing Event Types

```kotlin
sealed interface ServerProcessingEvent {
    data class Processing(val progress: Float, val stage: String) : ServerProcessingEvent
    data class Complete(val resultUrl: String) : ServerProcessingEvent
    data class Failed(val reason: String) : ServerProcessingEvent
}
```

## SSE Connector for Upload Progress

Uses Ktor's built-in SSE plugin to observe server-side processing progress after upload completes.

```kotlin
class UploadProgressSseConnector(
    private val httpClient: HttpClient
) {
    fun observeProgress(uploadId: String): Flow<ServerProcessingEvent> = flow {
        httpClient.sse(
            urlString = constructRoute("/uploads/$uploadId/progress")
        ) {
            incoming.collect { event ->
                val data = event.data ?: return@collect
                val parsed = Json.decodeFromString<ServerProcessingEventDto>(data)
                emit(parsed.toDomain())
            }
        }
    }
    // See kmp-sse-client skill for full SSE setup with reconnection
}
```

## Combined UI State

```kotlin
data class UploadScreenState(
    val uploadProgress: Float = 0f,        // Local: chunks sent
    val serverProgress: Float = 0f,         // Server: processing progress
    val serverStage: String = "",           // Server: current processing stage
    val overallStatus: OverallUploadStatus = OverallUploadStatus.Idle
)

enum class OverallUploadStatus {
    Idle, Uploading, ServerProcessing, Complete, Failed
}
```

## ViewModel Merging Two Flows

The ViewModel observes two distinct progress streams:

1. **Local upload progress** from `BackgroundTaskScheduler.observeTaskStatus()` -- tracks chunk upload progress
2. **Server processing progress** from `UploadProgressSseConnector.observeProgress()` -- tracks server-side work after upload completes

```kotlin
class UploadViewModel(
    private val scheduler: BackgroundTaskScheduler,  // See kmp-background-task
    private val sseConnector: UploadProgressSseConnector,
    private val dispatchers: DispatcherProvider
) : ViewModel() {

    private val _state = MutableStateFlow(UploadScreenState())
    val state = _state.asStateFlow()

    fun startUpload(filePath: String, uploadUrl: String) {
        val taskId = UUID.randomUUID().toString()
        scheduler.scheduleUpload(taskId, filePath, uploadUrl)
        
        // Observe local upload progress
        viewModelScope.launch {
            scheduler.observeTaskStatus(taskId).collect { status ->
                when (status) {
                    is BackgroundTaskStatus.Running -> {
                        _state.update { it.copy(
                            uploadProgress = status.progress,
                            overallStatus = OverallUploadStatus.Uploading
                        )}
                    }
                    is BackgroundTaskStatus.Succeeded -> {
                        // Upload complete, start observing server processing
                        observeServerProcessing(taskId)
                    }
                    is BackgroundTaskStatus.Failed -> {
                        _state.update { it.copy(
                            overallStatus = OverallUploadStatus.Failed
                        )}
                    }
                    else -> {}
                }
            }
        }
    }

    private fun observeServerProcessing(uploadId: String) {
        _state.update { it.copy(overallStatus = OverallUploadStatus.ServerProcessing) }
        viewModelScope.launch {
            sseConnector.observeProgress(uploadId).collect { event ->
                when (event) {
                    is ServerProcessingEvent.Processing -> {
                        _state.update { it.copy(
                            serverProgress = event.progress,
                            serverStage = event.stage
                        )}
                    }
                    is ServerProcessingEvent.Complete -> {
                        _state.update { it.copy(
                            overallStatus = OverallUploadStatus.Complete,
                            serverProgress = 1f
                        )}
                    }
                    is ServerProcessingEvent.Failed -> {
                        _state.update { it.copy(
                            overallStatus = OverallUploadStatus.Failed
                        )}
                    }
                }
            }
        }
    }
}
```

## Cross-References

- **kmp-background-task** -- Scheduling uploads that survive app backgrounding, `BackgroundTaskScheduler` contract and platform implementations
- **kmp-chunked-upload** -- Splitting files into chunks, retry logic, and `UploadManager` interface
- **kmp-sse-client** -- Full SSE client setup with Ktor plugin, reconnection handling, and event parsing patterns
- **kmp-dispatcher-provider** -- Controlling coroutine execution context for background and UI work
