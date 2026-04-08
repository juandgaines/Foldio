# Chunked Upload Template Code

Complete implementation of file upload with chunk resumption, retries, and progress tracking.

> **Error handling:** All return types use the custom `Result<D, E>` sealed interface
> from `core:domain` — **not** Kotlin's `kotlin.Result`. See the **kmp-error-handling** skill
> for the full `Result`, `DataError`, and extension definitions.

## 1. Upload Models (Domain)

```kotlin
// core/data/uploads/UploadModels.kt
package com.<yourcompany>.core.data.uploads

import kotlinx.serialization.Serializable
import com.<yourcompany>.core.domain.Error

sealed interface UploadProgress {
    object Initiating : UploadProgress

    data class Uploading(
        val uploadId: String,
        val currentChunk: Int,
        val totalChunks: Int,
        val bytesUploaded: Long,
        val percentComplete: Int = (bytesUploaded * 100 / (currentChunk * CHUNK_SIZE_BYTES)).toInt()
    ) : UploadProgress

    data class Complete(val uploadId: String) : UploadProgress

    data class Failed(val error: UploadError) : UploadProgress
}

const val CHUNK_SIZE_BYTES = 5_242_880L // 5MB

sealed interface UploadError : Error {
    object InitiationFailed : UploadError
    object ChunkUploadFailed : UploadError
    object CompletionFailed : UploadError
    object FileNotFound : UploadError
    object FileReadFailed : UploadError
    object ChecksumFailed : UploadError
}
```

## 2. API Request/Response DTOs

```kotlin
// core/data/uploads/dto/InitiateUploadDto.kt
package com.<yourcompany>.core.data.uploads.dto

import kotlinx.serialization.Serializable

@Serializable
data class InitiateUploadRequest(
    val filename: String,
    val mimeType: String,
    val fileSize: Long,
    val totalChunks: Int,
    val checksumSha256: String
)

@Serializable
data class InitiateUploadResponse(
    val uploadId: String,
    val preSignedUrls: List<String> = emptyList()
)

// core/data/uploads/dto/UploadChunkDto.kt
package com.<yourcompany>.core.data.uploads.dto

import kotlinx.serialization.Serializable

// Note: Sent as multipart/form-data, not JSON
@Serializable
data class UploadChunkRequest(
    val partNumber: Int,
    val checksumSha256: String
    // Binary chunk data sent as form part
)

@Serializable
data class UploadChunkResponse(
    val uploadId: String,
    val partNumber: Int,
    val checksumSha256: String
)

// core/data/uploads/dto/CompleteUploadDto.kt
package com.<yourcompany>.core.data.uploads.dto

import kotlinx.serialization.Serializable

@Serializable
data class CompleteUploadRequest(
    val uploadId: String,
    val chunks: List<ChunkChecksum>
)

@Serializable
data class ChunkChecksum(
    val partNumber: Int,
    val checksumSha256: String
)

@Serializable
data class CompleteUploadResponse(
    val uploadId: String,
    val fileUrl: String,
    val fileSize: Long,
    val completedAt: Long
)
```

## 3. File Reader Error Type & Platform-Specific Implementation

```kotlin
// core/data/files/FileReaderErrors.kt
package com.<yourcompany>.core.data.files

import com.<yourcompany>.core.domain.Error

sealed interface FileReaderError : Error {
    object FileNotFound : FileReaderError
    object ReadFailed : FileReaderError
    object ChecksumFailed : FileReaderError
}
```

```kotlin
// core/data/files/FileReader.kt
package com.<yourcompany>.core.data.files

import com.<yourcompany>.core.domain.Result

expect class FileReader {
    suspend fun getFileSize(filePath: String): Result<Long, FileReaderError>

    suspend fun readChunk(
        filePath: String,
        offset: Long,
        size: Long
    ): Result<ByteArray, FileReaderError>

    suspend fun computeSha256(filePath: String): Result<String, FileReaderError>
}

// Android Implementation
// core/data/androidMain/kotlin/com/yourcompany/core/data/files/FileReader.android.kt
package com.<yourcompany>.core.data.files

import android.content.Context
import java.io.File
import java.security.MessageDigest
import com.<yourcompany>.core.domain.Result

actual class FileReader(private val context: Context) {
    actual suspend fun getFileSize(filePath: String): Result<Long, FileReaderError> {
        return try {
            val file = File(filePath)
            if (!file.exists()) return Result.Failure(FileReaderError.FileNotFound)
            Result.Success(file.length())
        } catch (e: Exception) {
            Result.Failure(FileReaderError.ReadFailed)
        }
    }

    actual suspend fun readChunk(
        filePath: String,
        offset: Long,
        size: Long
    ): Result<ByteArray, FileReaderError> {
        return try {
            val file = File(filePath)
            if (!file.exists()) return Result.Failure(FileReaderError.FileNotFound)
            val chunk = ByteArray(size.toInt())
            file.inputStream().use { stream ->
                stream.skip(offset)
                stream.read(chunk)
            }
            Result.Success(chunk)
        } catch (e: Exception) {
            Result.Failure(FileReaderError.ReadFailed)
        }
    }

    actual suspend fun computeSha256(filePath: String): Result<String, FileReaderError> {
        return try {
            val file = File(filePath)
            if (!file.exists()) return Result.Failure(FileReaderError.FileNotFound)
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { stream ->
                val buffer = ByteArray(8192)
                var bytesRead: Int
                while (stream.read(buffer).also { bytesRead = it } != -1) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            Result.Success(hash)
        } catch (e: Exception) {
            Result.Failure(FileReaderError.ChecksumFailed)
        }
    }
}

// iOS Implementation
// core/data/iosMain/kotlin/com/yourcompany/core/data/files/FileReader.ios.kt
package com.<yourcompany>.core.data.files

import kotlinx.cinterop.*
import platform.Foundation.*
import platform.CommonCrypto.*
import com.<yourcompany>.core.domain.Result

actual class FileReader {
    actual suspend fun getFileSize(filePath: String): Result<Long, FileReaderError> {
        return try {
            val manager = NSFileManager.defaultManager()
            val size = manager.attributesOfItemAtPath(filePath, null)
                ?.get(NSFileSize) as? NSNumber
                ?: return Result.Failure(FileReaderError.FileNotFound)
            Result.Success(size.longValue)
        } catch (e: Exception) {
            Result.Failure(FileReaderError.ReadFailed)
        }
    }

    actual suspend fun readChunk(
        filePath: String,
        offset: Long,
        size: Long
    ): Result<ByteArray, FileReaderError> {
        return try {
            val url = NSURL.fileURLWithPath(filePath)
            val data = NSData(contentsOfURL = url)
                ?: return Result.Failure(FileReaderError.FileNotFound)
            val chunk = data.subdataWithRange(NSRange(offset.toULong(), size.toULong()))
            val bytes = ByteArray(chunk?.length?.toInt() ?: 0)
            Result.Success(bytes)
        } catch (e: Exception) {
            Result.Failure(FileReaderError.ReadFailed)
        }
    }

    actual suspend fun computeSha256(filePath: String): Result<String, FileReaderError> {
        return try {
            val url = NSURL.fileURLWithPath(filePath)
            val data = NSData(contentsOfURL = url)
                ?: return Result.Failure(FileReaderError.FileNotFound)
            val hash = data.commonCrypto_SHA256() // Custom extension
            Result.Success(hash ?: "")
        } catch (e: Exception) {
            Result.Failure(FileReaderError.ChecksumFailed)
        }
    }
}
```

## 4. Upload Manager

```kotlin
// core/data/uploads/UploadManager.kt
package com.<yourcompany>.core.data.uploads

import io.ktor.client.*
import io.ktor.client.request.forms.*
import io.ktor.http.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import com.<yourcompany>.core.data.files.FileReader
import com.<yourcompany>.core.data.uploads.dto.*
import com.<yourcompany>.core.domain.Result
import com.<yourcompany>.core.database.UploadDao

class UploadManager(
    private val httpClient: HttpClient,
    private val fileReader: FileReader,
    private val uploadDao: UploadDao,
    private val serverUrl: String
) {
    fun uploadFile(filePath: String): Flow<UploadProgress> = flow {
        emit(UploadProgress.Initiating)

        // Step 1: Get file size & checksum
        val fileSize = when (val result = fileReader.getFileSize(filePath)) {
            is Result.Success -> result.data
            is Result.Failure -> {
                emit(UploadProgress.Failed(UploadError.FileNotFound))
                return@flow
            }
        }

        val fileChecksum = when (val result = fileReader.computeSha256(filePath)) {
            is Result.Success -> result.data
            is Result.Failure -> {
                emit(UploadProgress.Failed(UploadError.ChecksumFailed))
                return@flow
            }
        }

        // Step 2: Initiate upload
        val totalChunks = ((fileSize + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES).toInt()
        val uploadId = when (val result = initiateUpload(filePath, fileSize, totalChunks, fileChecksum)) {
            is Result.Success -> result.data
            is Result.Failure -> {
                emit(UploadProgress.Failed(result.error))
                return@flow
            }
        }

        // Check for resumed upload
        val existingUpload = uploadDao.getUpload(uploadId)
        val startChunk = existingUpload?.chunksCompleted?.size ?: 0

        // Step 3: Upload chunks
        var bytesUploaded = startChunk * CHUNK_SIZE_BYTES

        for (chunkIdx in startChunk until totalChunks) {
            val offset = chunkIdx.toLong() * CHUNK_SIZE_BYTES
            val chunkSize = minOf(CHUNK_SIZE_BYTES, fileSize - offset)

            val chunkData = when (val result = fileReader.readChunk(filePath, offset, chunkSize)) {
                is Result.Success -> result.data
                is Result.Failure -> {
                    emit(UploadProgress.Failed(UploadError.FileReadFailed))
                    return@flow
                }
            }

            val chunkChecksum = when (val result = computeChunkChecksum(chunkData)) {
                is Result.Success -> result.data
                is Result.Failure -> {
                    emit(UploadProgress.Failed(UploadError.ChecksumFailed))
                    return@flow
                }
            }

            val uploadedChunk = uploadChunkWithRetry(uploadId, chunkIdx + 1, chunkData, chunkChecksum)
            if (uploadedChunk) {
                bytesUploaded += chunkSize
                uploadDao.updateUploadProgress(uploadId, chunkIdx + 1)
                emit(
                    UploadProgress.Uploading(
                        uploadId = uploadId,
                        currentChunk = chunkIdx + 1,
                        totalChunks = totalChunks,
                        bytesUploaded = bytesUploaded
                    )
                )
            } else {
                emit(UploadProgress.Failed(UploadError.ChunkUploadFailed))
                return@flow
            }
        }

        // Step 4: Complete upload
        val chunkChecksums = (1..totalChunks).map { idx ->
            ChunkChecksum(
                partNumber = idx,
                checksumSha256 = computeChunkChecksum(ByteArray(0)).let {
                    if (it is Result.Success) it.data else ""
                }
            )
        }
        
        when (val result = completeUpload(uploadId, chunkChecksums)) {
            is Result.Success -> {
                uploadDao.markUploadComplete(uploadId)
                emit(UploadProgress.Complete(uploadId))
            }
            is Result.Failure -> {
                emit(UploadProgress.Failed(result.error))
            }
        }
    }

    private suspend fun initiateUpload(
        filename: String,
        fileSize: Long,
        totalChunks: Int,
        checksum: String
    ): Result<String, UploadError> {
        return try {
            val response: InitiateUploadResponse = httpClient.post(
                "$serverUrl/uploads/init"
            ) {
                contentType(ContentType.Application.Json)
                setBody(InitiateUploadRequest(
                    filename = filename,
                    mimeType = "application/octet-stream",
                    fileSize = fileSize,
                    totalChunks = totalChunks,
                    checksumSha256 = checksum
                ))
            }.body()
            Result.Success(response.uploadId)
        } catch (e: Exception) {
            Result.Failure(UploadError.InitiationFailed)
        }
    }

    private suspend fun uploadChunkWithRetry(
        uploadId: String,
        partNumber: Int,
        chunkData: ByteArray,
        chunkChecksum: String
    ): Boolean {
        var attempt = 0
        while (attempt < 3) {
            try {
                httpClient.submitFormWithBinaryData(
                    url = "$serverUrl/uploads/$uploadId/chunks",
                    formData = formData {
                        append("partNumber", partNumber.toString())
                        append("checksumSha256", chunkChecksum)
                        append("chunk", chunkData, Headers.build {
                            append(HttpHeaders.ContentType, "application/octet-stream")
                        })
                    }
                )
                return true
            } catch (e: Exception) {
                attempt++
                if (attempt < 3) {
                    delay(exponentialBackoff(attempt))
                }
            }
        }
        return false
    }

    private suspend fun completeUpload(
        uploadId: String,
        chunks: List<ChunkChecksum>
    ): Result<String, UploadError> {
        return try {
            val response: CompleteUploadResponse = httpClient.post(
                "$serverUrl/uploads/$uploadId/complete"
            ) {
                contentType(ContentType.Application.Json)
                setBody(CompleteUploadRequest(uploadId, chunks))
            }.body()
            Result.Success(response.fileUrl)
        } catch (e: Exception) {
            Result.Failure(UploadError.CompletionFailed)
        }
    }

    private suspend fun computeChunkChecksum(data: ByteArray): Result<String, UploadError> {
        return try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            digest.update(data)
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            Result.Success(hash)
        } catch (e: Exception) {
            Result.Failure(UploadError.ChecksumFailed)
        }
    }

    private fun exponentialBackoff(attempt: Int): Long {
        return (1000L * (1 shl (attempt - 1))).coerceAtMost(30_000L)
    }
}
```

## 5. Upload DAO (Room)

```kotlin
// core/database/UploadDao.kt
package com.<yourcompany>.core.database

import androidx.room.*

@Entity("uploads")
data class UploadEntity(
    @PrimaryKey val uploadId: String,
    val filePath: String,
    @ColumnInfo("chunks_completed") val chunksCompleted: List<Int> = emptyList(),
    @ColumnInfo("created_at") val createdAt: Long = System.currentTimeMillis(),
    val completed: Boolean = false
)

@Dao
interface UploadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUpload(upload: UploadEntity)

    @Query("SELECT * FROM uploads WHERE uploadId = :uploadId")
    suspend fun getUpload(uploadId: String): UploadEntity?

    @Query("UPDATE uploads SET chunks_completed = chunks_completed || :chunkIndex WHERE uploadId = :uploadId")
    suspend fun updateUploadProgress(uploadId: String, chunkIndex: Int)

    @Query("UPDATE uploads SET completed = 1 WHERE uploadId = :uploadId")
    suspend fun markUploadComplete(uploadId: String)
}
```

## 6. ViewModel Integration

```kotlin
// feature/<name>/presentation/src/commonMain/kotlin/com/yourcompany/feature/<name>/presentation/UploadViewModel.kt
package com.<yourcompany>.feature.<name>.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.<yourcompany>.core.data.uploads.*
import kotlinx.coroutines.flow.*

class UploadViewModel(
    private val uploadManager: UploadManager
) : ViewModel() {
    private val _uploadProgress = MutableStateFlow<UploadProgress>(UploadProgress.Initiating)
    val uploadProgress: StateFlow<UploadProgress> = _uploadProgress.asStateFlow()

    fun uploadFile(filePath: String) {
        viewModelScope.launch {
            uploadManager.uploadFile(filePath)
                .collect { progress ->
                    _uploadProgress.value = progress
                }
        }
    }
}
```

## 7. Koin Dependency Injection Setup

```kotlin
// core/data/di/DataModule.kt
package com.<yourcompany>.core.data.di

import com.<yourcompany>.core.data.uploads.UploadManager
import com.<yourcompany>.core.data.files.FileReader
import org.koin.core.module.Module
import org.koin.dsl.module

val uploadDataModule: Module = module {
    single<UploadManager> {
        UploadManager(
            httpClient = get(),
            fileReader = get(),
            uploadDao = get(),
            serverUrl = "https://api.example.com" // Configure from BuildKonfig
        )
    }
    
    single<FileReader> {
        FileReader(get()) // Pass Context on Android
    }
}
```
