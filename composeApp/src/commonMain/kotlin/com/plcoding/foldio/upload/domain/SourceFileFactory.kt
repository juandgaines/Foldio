package com.plcoding.foldio.upload.domain

import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.filepicker.PickedFile

/**
 * Bridges a [PickedFile] returned by the OS file picker into a
 * [SourceFile] the encrypted-upload pipeline can stream.
 *
 * Lives in `upload/domain` because the [SourceFile] lifecycle (open
 * handle, ranged reads, close) belongs to the upload feature. Platform
 * actuals are owned by the data/shared layer (e.g. Android opens via
 * `ContentResolver.openInputStream(uri)` + persistable URI permission;
 * iOS opens via `NSFileHandle` + security-scoped resource).
 *
 * [create] is suspending because both Android (`openFileDescriptor` +
 * cursor query) and iOS (`NSFileManager` attribute lookup + handle open)
 * do blocking IO that must run off the main thread. Implementations
 * dispatch onto an IO dispatcher and honor structured cancellation —
 * never swallow [kotlinx.coroutines.CancellationException].
 *
 * Failure surface:
 *  - [UploadError.SourceUnreadable] when the picked reference cannot be
 *    re-opened (deleted between pick + read, permissions revoked, etc.).
 */
interface SourceFileFactory {
    suspend fun create(picked: PickedFile): Result<SourceFile, UploadError.SourceUnreadable>
}
