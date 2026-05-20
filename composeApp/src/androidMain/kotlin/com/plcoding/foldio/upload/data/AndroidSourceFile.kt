package com.plcoding.foldio.upload.data

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.SourceFileFactory
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.FileInputStream

/**
 * Android [SourceFile] backed by a `content://` Uri opened through
 * [ContentResolver.openFileDescriptor]. Uses a [ParcelFileDescriptor] + raw
 * [FileInputStream] so the upload pipeline can seek to chunk offsets without
 * re-opening the stream on every read.
 *
 * The picker actual (`FilePicker.android.kt`) called
 * `takePersistableUriPermission` at pick-time, so the Uri remains re-openable
 * across the upload run (and across process death for the R5.2c Worker resume
 * path).
 */
internal class AndroidSourceFile(
    private val resolver: ContentResolver,
    private val uri: Uri,
    override val displayName: String,
    override val mimeType: String,
    override val length: Long,
) : SourceFile {

    private val pfd: ParcelFileDescriptor = resolver.openFileDescriptor(uri, "r")
        ?: throw IllegalStateException("openFileDescriptor returned null for picked source")
    private val stream: FileInputStream = FileInputStream(pfd.fileDescriptor)
    private val channel = stream.channel

    override suspend fun readChunk(offset: Long, length: Int): ByteArray {
        currentCoroutineContext().ensureActive()
        channel.position(offset)
        val buffer = ByteArray(length)
        var total = 0
        while (total < length && currentCoroutineContext().isActive) {
            val read = stream.read(buffer, total, length - total)
            if (read <= 0) break
            total += read
        }
        currentCoroutineContext().ensureActive()
        return if (total == length) buffer else buffer.copyOf(total)
    }

    override fun close() {
        runCatching { stream.close() }
        runCatching { pfd.close() }
    }
}

/**
 * Android [SourceFileFactory] — wraps a [PickedFile.reference] (a
 * `content://` Uri string) into an [AndroidSourceFile]. Re-queries
 * [OpenableColumns.SIZE] at open-time as a sanity check against
 * [PickedFile.plaintextSize] from pick-time (covers truncate-after-pick).
 *
 * Open uses blocking ContentResolver IO, so [create] dispatches onto the
 * injected IO dispatcher. The `try/catch` rethrows [CancellationException]
 * explicitly so structured cancellation propagates — never `runCatching`
 * around blocking calls in a suspend context.
 */
internal class AndroidSourceFileFactory(
    private val resolver: ContentResolver,
    private val dispatchers: DispatcherProvider,
) : SourceFileFactory {

    override suspend fun create(
        picked: PickedFile,
    ): Result<SourceFile, UploadError.SourceUnreadable> = withContext(dispatchers.io) {
        val uri = try {
            Uri.parse(picked.reference)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext Result.Failure(
                UploadError.SourceUnreadable(cause = e, detail = "uri parse failed"),
            )
        }
        try {
            val verifiedLength = querySize(resolver, uri) ?: picked.plaintextSize
            val file = AndroidSourceFile(
                resolver = resolver,
                uri = uri,
                displayName = picked.displayName,
                mimeType = picked.mimeType,
                length = verifiedLength,
            )
            Result.Success(file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Failure(
                UploadError.SourceUnreadable(cause = e, detail = "open failed"),
            )
        }
    }
}

private fun querySize(resolver: ContentResolver, uri: Uri): Long? {
    return resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
        } else {
            null
        }
    }
}
