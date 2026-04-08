# Background Task Template Code

Platform-specific implementations for scheduling and running long-lived tasks (uploads, sync) that survive app backgrounding.

> **Error handling:** All return types use the custom `Result<D, E>` sealed interface
> from `core:domain` — **not** Kotlin's `kotlin.Result`. See the **kmp-error-handling** skill.

## 1. Shared Models & Contract

```kotlin
// core/data/background/BackgroundTaskStatus.kt
package com.<yourcompany>.core.data.background

sealed interface BackgroundTaskStatus {
    object Pending : BackgroundTaskStatus
    data class Running(val progress: Float) : BackgroundTaskStatus
    object Succeeded : BackgroundTaskStatus
    data class Failed(val reason: String) : BackgroundTaskStatus
    object Cancelled : BackgroundTaskStatus
}

data class BackgroundTaskInfo(
    val taskId: String,
    val type: TaskType,
    val status: BackgroundTaskStatus,
    val createdAt: Long
)

enum class TaskType {
    UPLOAD, SYNC, DOWNLOAD
}
```

```kotlin
// core/data/background/BackgroundTaskScheduler.kt
package com.<yourcompany>.core.data.background

import kotlinx.coroutines.flow.Flow

expect class BackgroundTaskScheduler {
    fun scheduleUpload(taskId: String, filePath: String, uploadUrl: String)
    fun scheduleSync(taskId: String)
    fun cancelTask(taskId: String)
    fun observeTaskStatus(taskId: String): Flow<BackgroundTaskStatus>
}
```

## 2. Room DAO for Task Persistence

```kotlin
// core/database/BackgroundTaskDao.kt
package com.<yourcompany>.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity("background_tasks")
data class BackgroundTaskEntity(
    @PrimaryKey val taskId: String,
    val type: String,              // "UPLOAD", "SYNC", "DOWNLOAD"
    val status: String,            // "PENDING", "RUNNING", "SUCCEEDED", "FAILED", "CANCELLED"
    val progress: Float = 0f,
    val errorMessage: String? = null,
    val payload: String,           // JSON-encoded task params (filePath, uploadUrl, etc.)
    @ColumnInfo("created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo("updated_at") val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface BackgroundTaskDao {
    @Query("SELECT * FROM background_tasks WHERE taskId = :taskId")
    fun observeTask(taskId: String): Flow<BackgroundTaskEntity?>

    @Query("SELECT * FROM background_tasks WHERE taskId = :taskId")
    suspend fun getTask(taskId: String): BackgroundTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: BackgroundTaskEntity)

    @Query("UPDATE background_tasks SET status = :status, progress = :progress, updated_at = :updatedAt WHERE taskId = :taskId")
    suspend fun updateProgress(taskId: String, status: String, progress: Float, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE background_tasks SET status = 'FAILED', error_message = :error, updated_at = :updatedAt WHERE taskId = :taskId")
    suspend fun markFailed(taskId: String, error: String, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM background_tasks WHERE status IN ('PENDING', 'RUNNING') ORDER BY created_at")
    fun observePendingTasks(): Flow<List<BackgroundTaskEntity>>
}
```

## 6. ViewModel Integration

```kotlin
// upload/presentation/BackgroundUploadViewModel.kt
package com.<yourcompany>.feature.upload.presentation

import com.<yourcompany>.core.data.background.*
import kotlinx.coroutines.flow.*
import java.util.UUID

class BackgroundUploadViewModel(
    private val scheduler: BackgroundTaskScheduler
) : ViewModel() {

    private val _taskStatus = MutableStateFlow<BackgroundTaskStatus>(BackgroundTaskStatus.Pending)
    val taskStatus: StateFlow<BackgroundTaskStatus> = _taskStatus.asStateFlow()

    private var currentTaskId: String? = null

    fun startUpload(filePath: String, uploadUrl: String) {
        val taskId = UUID.randomUUID().toString()
        currentTaskId = taskId

        scheduler.scheduleUpload(taskId, filePath, uploadUrl)

        viewModelScope.launch {
            scheduler.observeTaskStatus(taskId).collect { status ->
                _taskStatus.value = status
            }
        }
    }

    fun cancelUpload() {
        currentTaskId?.let { scheduler.cancelTask(it) }
    }
}
```

## 7. Koin Registration

```kotlin
// Android
actual val platformBackgroundModule = module {
    singleOf(::AndroidBackgroundTaskScheduler) bind BackgroundTaskScheduler::class
}

// iOS
actual val platformBackgroundModule = module {
    singleOf(::IosBackgroundTaskScheduler) bind BackgroundTaskScheduler::class
    singleOf(::BackgroundUploadSessionManager) // For large uploads
}

// Desktop
actual val platformBackgroundModule = module {
    singleOf(::DesktopBackgroundTaskScheduler) bind BackgroundTaskScheduler::class
}
```
