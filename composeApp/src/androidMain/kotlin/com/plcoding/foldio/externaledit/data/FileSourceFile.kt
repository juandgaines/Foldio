package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.upload.domain.SourceFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

/**
 * [SourceFile] backed by a plain on-disk [File] — the decrypted edit temp the
 * external editor wrote back to (ADR-020 CLOSE path). The upload pipeline reads
 * it chunk-by-chunk, re-encrypting under the master key with the new version's
 * nonce, exactly like a picked file.
 *
 * Unlike [com.plcoding.foldio.upload.data.AndroidSourceFile] this wraps an
 * already-decrypted internal temp (no `content://` / persistable grant), so
 * [length] is the file's current size after the editor's writes — the source of
 * truth for the new version's `plaintextSize`.
 */
internal class FileSourceFile(
    private val file: File,
    override val displayName: String,
    override val mimeType: String,
    private val dispatchers: DispatcherProvider,
) : SourceFile {

    // Captured at construction. Load-bearing: this becomes the new version's
    // plaintextSize, so it must reflect the editor's WRITTEN bytes. Safe because
    // the editor closes the file (flushing its writes) BEFORE the close-listener
    // constructs this source in captureNewVersion — the file is final by then.
    override val length: Long = file.length()

    private val raf: RandomAccessFile = RandomAccessFile(file, "r")

    override suspend fun readChunk(offset: Long, length: Int): ByteArray =
        withContext(dispatchers.io) {
            currentCoroutineContext().ensureActive()
            raf.seek(offset)
            val buffer = ByteArray(length)
            var total = 0
            while (total < length && currentCoroutineContext().isActive) {
                val read = raf.read(buffer, total, length - total)
                if (read <= 0) break
                total += read
            }
            currentCoroutineContext().ensureActive()
            if (total == length) buffer else buffer.copyOf(total)
        }

    override fun close() {
        runCatching { raf.close() }
    }
}
