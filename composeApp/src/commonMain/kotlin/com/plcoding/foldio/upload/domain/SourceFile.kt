package com.plcoding.foldio.upload.domain

/**
 * Platform-agnostic handle to a plaintext file that the encrypted upload
 * pipeline will read chunk-by-chunk.
 *
 * - **Android (R5.2)** will wrap a `content://` Uri via `ContentResolver`
 *   plus a `ParcelFileDescriptor` for random reads.
 * - **iOS (R5.2)** will wrap an `NSURL` plus `NSFileHandle` for ranged reads.
 *
 * Modeled as an `interface` (not `expect class`) so the platform actuals can
 * land in R5.2 without requiring an `expect/actual` stub here. Production
 * handles are constructed by the platform picker in R5.2 and dispatched into
 * the upload pipeline via Koin / parameter injection. The `commonTest`
 * in-memory implementation lives in `composeApp/src/commonTest/.../upload/`.
 */
interface SourceFile {

    /** Display name; used as the default `fileName` on `/uploads/initiate`. */
    val displayName: String

    /** MIME type as resolved by the platform. */
    val mimeType: String

    /** Total length of the plaintext content in bytes. */
    val length: Long

    /**
     * Reads up to [length] bytes starting at [offset]. Returns a fresh
     * `ByteArray` whose `.size` is exactly the number of bytes read
     * (`<= length`, ` == 0` indicates EOF).
     *
     * Implementations are responsible for keeping the underlying file
     * descriptor / iOS handle open across calls; [close] is the lifecycle
     * boundary.
     */
    suspend fun readChunk(offset: Long, length: Int): ByteArray

    /** Releases the underlying platform handle. */
    fun close()
}
