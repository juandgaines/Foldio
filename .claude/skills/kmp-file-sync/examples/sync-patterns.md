# File Sync with OCC Template Code

Complete implementation of bidirectional sync with conflict detection and resolution.

> **Error handling:** All return types use the custom `Result<D, E>` sealed interface
> from `core:domain` — **not** Kotlin's `kotlin.Result`. See the **kmp-error-handling** skill
> for the full `Result`, `DataError`, and extension definitions.

## 1. Sync Models (Domain)

```kotlin
// core/data/sync/SyncModels.kt
package com.<yourcompany>.core.data.sync

import kotlinx.serialization.Serializable

@Serializable
data class FileData(
    val id: String,
    val name: String,
    val content: String,
    val version: Long,
    val baseVersionId: String, // OCC version ID
    val lastModified: Long,
    val ownerId: String
)

@Serializable
data class FileDataDto(
    val id: String,
    val name: String,
    val content: String,
    val version: Long,
    val versionId: String,
    val lastModified: Long,
    val ownerId: String
)

@Serializable
data class SyncCursor(
    val cursor: String?,
    val isMore: Boolean
)

@Serializable
data class SyncPageDto(
    val files: List<FileDataDto>,
    val cursor: SyncCursor
)

enum class SyncStatus {
    IDLE, SYNCING, SYNCED, CONFLICT, ERROR
}

sealed interface ConflictResolution {
    data class AcceptRemote(val remoteData: FileData) : ConflictResolution
    data class AcceptLocal(val localData: FileData) : ConflictResolution
    data class Merged(val mergedData: FileData) : ConflictResolution
}

sealed interface SyncAction {
    object StartSync : SyncAction
    data class ConflictDetected(val file: FileData, val remoteVersion: FileData) : SyncAction
    data class SyncComplete : SyncAction
    data class SyncError(val message: String) : SyncAction
}

sealed interface SyncEvent {
    object SyncStarted : SyncEvent
    data class SyncProgress(val filesProcessed: Int) : SyncEvent
    object SyncComplete : SyncEvent
    data class ConflictDetected(val fileId: String) : SyncEvent
    data class Error(val message: String) : SyncEvent
}
```

## 2. Sync Error Types

```kotlin
// core/data/sync/SyncErrors.kt
package com.<yourcompany>.core.data.sync

import com.<yourcompany>.core.domain.Error

sealed interface FileWriteError : Error {
    object Conflict : FileWriteError
    object NetworkError : FileWriteError
    object NotFound : FileWriteError
}

sealed interface FileFetchError : Error {
    object NetworkError : FileFetchError
    object NotFound : FileFetchError
    object DeserializationError : FileFetchError
}

sealed interface ConflictResolveError : Error {
    object MergeFailed : ConflictResolveError
    object NetworkError : ConflictResolveError
    object StaleVersion : ConflictResolveError
}

class ConflictException(message: String) : Exception(message)
```

## 3. File Repository (OCC Logic)

```kotlin
// core/data/sync/FileRepository.kt
package com.<yourcompany>.core.data.sync

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.http.*
import com.<yourcompany>.core.domain.Result
import com.<yourcompany>.core.database.FileDao

class FileRepository(
    private val httpClient: HttpClient,
    private val fileDao: FileDao,
    private val conflictResolver: ConflictResolver,
    private val serverUrl: String
) {
    /**
     * Fetch file with OCC version ID.
     * Returns FileData with baseVersionId for future writes.
     * Uses httpClient.get() extension which returns Result<T, DataError.Remote>.
     */
    suspend fun fetchFile(fileId: String): Result<FileData, FileFetchError> {
        return try {
            val dto: FileDataDto = httpClient.get("$serverUrl/files/$fileId").body()
            val data = dto.toDomain()
            Result.Success(data)
        } catch (e: Exception) {
            Result.Failure(FileFetchError.NetworkError)
        }
    }

    /**
     * Update file with OCC check.
     * Fails if baseVersionId has changed server-side.
     */
    suspend fun updateFile(
        file: FileData,
        newContent: String
    ): Result<FileData, FileWriteError> {
        return try {
            val response: FileDataDto = httpClient.put(
                "$serverUrl/files/${file.id}"
            ) {
                contentType(ContentType.Application.Json)
                setBody(UpdateFileRequest(
                    content = newContent,
                    baseVersionId = file.baseVersionId
                ))
            }.body()

            // Update local database with new version
            fileDao.updateFile(response.toDomain())
            Result.Success(response.toDomain())
        } catch (e: Exception) {
            if (e is ConflictException) {
                Result.Failure(FileWriteError.Conflict)
            } else {
                Result.Failure(FileWriteError.NetworkError)
            }
        }
    }

    /**
     * Resolve conflict by selecting strategy.
     * Write resolved version with fresh OCC ID.
     */
    suspend fun resolveConflict(
        localFile: FileData,
        remoteFile: FileData,
        resolution: ConflictResolution
    ): Result<FileData, ConflictResolveError> {
        return try {
            val resolvedFile = when (resolution) {
                is ConflictResolution.AcceptRemote -> remoteFile
                is ConflictResolution.AcceptLocal -> {
                    val writeResult = updateFile(remoteFile, localFile.content)
                    when (writeResult) {
                        is Result.Success -> writeResult.data
                        is Result.Failure -> return Result.Failure(ConflictResolveError.NetworkError)
                    }
                }
                is ConflictResolution.Merged -> resolution.mergedData
            }

            fileDao.updateFile(resolvedFile)
            Result.Success(resolvedFile)
        } catch (e: Exception) {
            Result.Failure(ConflictResolveError.MergeFailed)
        }
    }
}

data class UpdateFileRequest(
    val content: String,
    val baseVersionId: String
)

fun FileDataDto.toDomain(): FileData = FileData(
    id = id,
    name = name,
    content = content,
    version = version,
    baseVersionId = versionId,
    lastModified = lastModified,
    ownerId = ownerId
)
```

## 4. Conflict Resolver (3-Way Merge)

```kotlin
// core/data/sync/ConflictResolver.kt
package com.<yourcompany>.core.data.sync

class ConflictResolver {
    /**
     * Three-way merge for text content.
     * Returns merged content or null if manual resolution needed.
     */
    fun mergeContent(
        baseContent: String,
        localContent: String,
        remoteContent: String
    ): String? {
        // Simple heuristic: if only one side changed, use that
        if (localContent == baseContent) return remoteContent
        if (remoteContent == baseContent) return localContent
        if (localContent == remoteContent) return localContent

        // Both changed: attempt line-based merge
        return mergeLines(baseContent, localContent, remoteContent)
    }

    private fun mergeLines(base: String, local: String, remote: String): String? {
        val baseLines = base.split("\n")
        val localLines = local.split("\n")
        val remoteLines = remote.split("\n")

        // Simple line-based merge: if same number of lines, merge line-by-line
        if (localLines.size == baseLines.size && remoteLines.size == baseLines.size) {
            return localLines.mapIndexed { idx, line ->
                val baseLine = baseLines[idx]
                val remoteLine = remoteLines[idx]

                when {
                    line == baseLine -> remoteLine // Remote changed
                    remoteLine == baseLine -> line  // Local changed
                    line == remoteLine -> line      // Both same
                    else -> "$line <<<\n$remoteLine >>>" // Conflict marker
                }
            }.joinToString("\n")
        }

        // Structural changes (line count differs): manual merge needed
        return null
    }

    /**
     * Detect if content has merge conflict markers.
     */
    fun hasMergeConflicts(content: String): Boolean {
        return content.contains("<<<") && content.contains(">>>")
    }
}
```

## 5. Full Sync Manager (Pagination + Batch)

```kotlin
// core/data/sync/FullSyncManager.kt
package com.<yourcompany>.core.data.sync

import io.ktor.client.*
import io.ktor.client.request.*
import kotlinx.coroutines.flow.*
import com.<yourcompany>.core.database.FileDao

class FullSyncManager(
    private val httpClient: HttpClient,
    private val fileDao: FileDao,
    private val conflictResolver: ConflictResolver,
    private val serverUrl: String
) {
    fun syncAllFiles(): Flow<SyncEvent> = flow {
        emit(SyncEvent.SyncStarted)

        var cursor: String? = null
        var filesProcessed = 0
        val batchSize = 50

        try {
            while (true) {
                // Fetch batch with cursor
                val pageDto: SyncPageDto = httpClient.get(
                    "$serverUrl/files/sync"
                ) {
                    parameter("cursor", cursor)
                    parameter("limit", batchSize)
                }.body()

                // Convert and insert all files from batch
                val domainsToInsert = pageDto.files.map { it.toDomain() }

                // Check for local conflicts before batch insert
                val conflicts = mutableListOf<Pair<FileData, FileData>>()
                for (remoteFile in domainsToInsert) {
                    val localFile = fileDao.getFile(remoteFile.id)
                    if (localFile != null && localFile.baseVersionId != remoteFile.baseVersionId) {
                        conflicts.add(localFile to remoteFile)
                    }
                }

                // Insert/update files in single transaction
                fileDao.upsertFiles(domainsToInsert)
                filesProcessed += domainsToInsert.size
                emit(SyncEvent.SyncProgress(filesProcessed))

                // Emit conflicts for resolution
                for ((local, remote) in conflicts) {
                    emit(SyncEvent.ConflictDetected(local.id))
                }

                // Check for more batches
                if (!pageDto.cursor.isMore) break
                cursor = pageDto.cursor.cursor
            }

            emit(SyncEvent.SyncComplete)
        } catch (e: Exception) {
            emit(SyncEvent.Error(e.message ?: "Unknown error"))
        }
    }
}
```

## 6. Sync DAO (Room)

```kotlin
// core/database/SyncDao.kt
package com.<yourcompany>.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity("files")
data class FileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val content: String,
    val version: Long,
    @ColumnInfo("base_version_id") val baseVersionId: String,
    @ColumnInfo("last_modified") val lastModified: Long,
    @ColumnInfo("owner_id") val ownerId: String
)

@Dao
interface FileDao {
    @Query("SELECT * FROM files WHERE id = :id")
    suspend fun getFile(id: String): FileEntity?

    @Query("SELECT * FROM files")
    fun getAllFiles(): Flow<List<FileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateFile(file: FileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFiles(files: List<FileEntity>)

    @Query("DELETE FROM files WHERE id = :id")
    suspend fun deleteFile(id: String)
}
```

## 7. Sync ViewModel Integration

```kotlin
// file/presentation/sync/SyncViewModel.kt
package com.<yourcompany>.file.presentation.sync

import com.<yourcompany>.core.domain.onSuccess
import com.<yourcompany>.core.domain.getOrNull
import kotlinx.coroutines.flow.*

sealed interface SyncViewEvent {
    data class ConflictDetected(val fileId: String, val local: FileData, val remote: FileData) : SyncViewEvent
    object SyncComplete : SyncViewEvent
}

class SyncViewModel(
    private val fullSyncManager: FullSyncManager,
    private val fileRepository: FileRepository
) : ViewModel() {
    private val _syncStatus = MutableStateFlow(SyncStatus.IDLE)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val _conflicts = MutableStateFlow<Map<String, Pair<FileData, FileData>>>(emptyMap())
    val conflicts: StateFlow<Map<String, Pair<FileData, FileData>>> = _conflicts.asStateFlow()

    private val _events = Channel<SyncViewEvent>()
    val events: Flow<SyncViewEvent> = _events.receiveAsFlow()

    fun startFullSync() {
        viewModelScope.launch {
            _syncStatus.value = SyncStatus.SYNCING

            fullSyncManager.syncAllFiles().collect { event ->
                when (event) {
                    SyncEvent.SyncStarted -> _syncStatus.value = SyncStatus.SYNCING
                    is SyncEvent.ConflictDetected -> {
                        _syncStatus.value = SyncStatus.CONFLICT
                        // Fetch both versions for conflict UI
                        val local = fileRepository.fetchFile(event.fileId)
                            .getOrNull() ?: return@collect
                        // Conflict remote version already in DB
                    }
                    SyncEvent.SyncComplete -> {
                        _syncStatus.value = SyncStatus.SYNCED
                        _events.send(SyncViewEvent.SyncComplete)
                    }
                    is SyncEvent.Error -> {
                        _syncStatus.value = SyncStatus.ERROR
                    }
                    else -> Unit
                }
            }
        }
    }

    fun resolveConflict(fileId: String, resolution: ConflictResolution) {
        viewModelScope.launch {
            val (local, remote) = _conflicts.value[fileId] ?: return@launch
            fileRepository.resolveConflict(local, remote, resolution)
            _conflicts.value = _conflicts.value - fileId
        }
    }
}
```
