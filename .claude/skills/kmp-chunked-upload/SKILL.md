---
name: kmp-chunked-upload
description: Upload large files in chunks with progress tracking and resume support. Use when implementing file uploads, multipart uploads, or chunked transfer in Android or KMP projects.
---

# KMP Chunked File Upload

Patterns for splitting large files, uploading chunks with retries, and verifying completion in Kotlin Multiplatform.

## Upload Flow

**Three-step protocol:**

1. **Initiate** — POST `/uploads/init` with file metadata (name, size, mimeType, totalChunks, checksum). Server returns `uploadId` and any pre-signed URLs. This marks the upload as "in progress" on the server.
2. **Upload chunks** — POST `/uploads/{uploadId}/chunks` with chunk data, part number, chunk checksum. Server validates chunk integrity and stores it. Client tracks which chunks succeeded for resume capability. On failure, retry individual chunks with exponential backoff.
3. **Complete** — POST `/uploads/{uploadId}/complete` with final checksum. Server assembles chunks, verifies integrity, returns final file URL/metadata. If verification fails, server may request specific chunks to be re-uploaded.

## Key Conventions

- **Chunk size:** 5MB default (configurable per platform)
- **Retry strategy:** exponential backoff, max 3 attempts per chunk
- **Checksum:** SHA-256 per chunk for corruption detection
- **Offset tracking:** persist in database for resume on app restart
- **UploadProgress sealed interface** — tracks state (initiating, uploading, complete, failed)

## Domain Interface

```kotlin
sealed interface UploadProgress {
    object Initiating : UploadProgress

    data class Uploading(
        val uploadId: String,
        val currentChunk: Int,
        val totalChunks: Int,
        val bytesUploaded: Long
    ) : UploadProgress

    data class Complete(val uploadId: String) : UploadProgress

    data class Failed(val error: UploadError) : UploadProgress
}

sealed interface UploadError : Error {
    object InitiationFailed : UploadError
    object ChunkUploadFailed : UploadError
    object CompletionFailed : UploadError
    object FileNotFound : UploadError
    object FileReadFailed : UploadError
    object ChecksumFailed : UploadError
}

interface UploadManager {
    fun uploadFile(filePath: String): Flow<UploadProgress>
}
```

## Key Design Rules

- ✓ Store upload state in Room (uploadId, chunks completed, file hash)
- ✓ Compute SHA-256 per chunk before upload
- ✓ Retry failed chunks with exponential backoff
- ✓ Cancel upload gracefully on user request
- ✓ Use platform FileReader (expect/actual) for memory efficiency
- ✓ Emit progress updates every 10% or chunk completion
- ✗ Do not load entire file into memory
- ✗ Do not re-upload completed chunks
- ✗ Do not block UI thread with file I/O

## Directory Structure

```
core/
  data/
    uploads/
      UploadManager.kt
      UploadModels.kt
    files/
      FileReader.kt       # expect
      FileReader.*.kt     # actual per platform
  database/
    UploadDao.kt
feature/
  <name>/
    presentation/
      upload/
        UploadScreenViewModel.kt
```

**Server-side progress:** After chunks are uploaded, the server may report processing progress (transcoding, indexing, etc.) via SSE events. See `kmp-background-task/examples/sse-progress-observation.md` for the complete integration pattern.

## See Also

- **examples/upload-template.md** — Full UploadManager implementation with retry logic
- **kmp-error-handling** skill — Custom `Result<D, E>` type used throughout (not Kotlin's `kotlin.Result`)
- **kmp-background-task** skill — WorkManager/BGTaskScheduler for uploads surviving app backgrounding
- **kmp-api-service** skill — Ktor client setup and API call patterns
- **kmp-dispatcher-provider** skill — Threading and coroutine dispatcher patterns
- **kmp-sse-client** skill — Server-side progress reporting after chunks are received and processed
- RFC 7578: Multipart Form Data (MIME types)
- Resumable Upload Protocol concepts
