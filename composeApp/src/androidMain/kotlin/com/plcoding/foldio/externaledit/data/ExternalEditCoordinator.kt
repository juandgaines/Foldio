package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.DecryptionException
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.data.DownloadCacheStore
import com.plcoding.foldio.downloads.data.FileContentResolver
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Holds the domain dependencies the [FoldioDocumentsProvider] needs and owns the
 * decrypt-out / encrypt-back-in logic (ADR-020). Bound as a Koin `single` in
 * `platformModule.android` and resolved from the global Koin context by the
 * OS-instantiated provider (a [android.provider.DocumentsProvider] cannot use
 * constructor injection).
 *
 * Crypto runs off the main thread; plaintext is never logged. A
 * **per-document lock** serialises concurrent edits of the same entry so two
 * editors can't race the same temp / mint two versions off the same base.
 */
internal class ExternalEditCoordinator(
    private val fileRepository: FileRepository,
    private val downloadCacheStore: DownloadCacheStore,
    private val fileDecryptor: FileDecryptor,
    private val fileContentResolver: FileContentResolver,
    private val uploadRepository: UploadRepository,
    private val editTempStore: EditTempStore,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {

    // One Mutex per edited document id, never removed. Removing on completion
    // would race a concurrent lockFor(docId) (it could mint a fresh Mutex
    // between release and remove, so two flows briefly hold different locks for
    // the same id). The map grows by one entry per distinct file ever edited in
    // a process lifetime — negligible for an interactive, low-frequency action,
    // and reset on process death. Correctness beats reclaiming a few Mutex objects.
    private val docLocks = ConcurrentHashMap<String, Mutex>()

    // The versionId the plaintext was DERIVED from at edit-open time, keyed by
    // docId. Read back at close time as the OCC `baseVersionId` so the server
    // can detect a between-open-and-close conflict (e.g. another device uploaded
    // a new version mid-edit via SSE-driven local cache mutation). Re-fetching
    // `currentVersionId` from the cache at close time would silently mask that
    // conflict and overwrite the other device's version. See spec 007.
    //
    // Same never-removed pattern as [docLocks]: each new [decryptToTemp]
    // overwrites the entry, so an immediate re-open uses the latest open-time
    // version. Negligible footprint.
    private val pinnedVersionIds = ConcurrentHashMap<String, String>()

    private fun lockFor(docId: String): Mutex =
        docLocks.getOrPut(docId) { Mutex() }

    /**
     * Metadata lookup for the provider's `query*` methods. Cache-first, with
     * ONE network refetch on a cache miss before giving up.
     *
     * Device-test #14 (rename → Edit "not found"): when the user renames a file
     * and immediately taps Edit, the SAF `queryDocument` callback can race the
     * post-rename Room upsert in edge cases (cold-start hydration window, an
     * SSE-triggered local invalidation that hasn't refetched yet, or a
     * test-only fake that did not stage the row). The previous behaviour was
     * to return null straight away, which caused `queryDocument` to return an
     * empty cursor — SAF surfaces that to the editor as "file not found",
     * confusing the user since the row is plainly visible in the list.
     *
     * Falling back to a single `refreshItem` round-trip keeps the happy path
     * (cache hit) one DAO read deep and only pays a network call on the rare
     * miss. The retry is bounded to one attempt so a genuinely-deleted item
     * still surfaces as null in a predictable time (rather than spinning).
     */
    suspend fun cachedItem(docId: String): Item? {
        val first = fileRepository.getCachedItem(docId)
        if (first != null) return first
        logger.info(
            tag = TAG,
            message = "cachedItem miss for $docId — refetching once before reporting absent",
        )
        // refreshItem upserts on success so the next getCachedItem reads the
        // freshly fetched row from the same cache the rest of the app uses.
        // Result failures are intentionally swallowed: a 404 means the item is
        // actually gone (invalidateItem will have cleared local state) and any
        // other failure leaves the cache untouched — the second read returns
        // null in either case, which is the same outcome the OS reported
        // before this guard.
        return when (fileRepository.refreshItem(docId)) {
            is Result.Success -> fileRepository.getCachedItem(docId)
            is Result.Failure -> null
        }
    }

    /**
     * Decrypts [docId]'s current version to its app-private no-backup edit temp
     * and returns the [File]. Held under the per-document lock for the whole
     * decrypt so a second open can't observe a half-written temp. The lock is
     * released when this returns — the file handle's lifetime is owned by the
     * caller's [ParcelFileDescriptor]; re-locking on CLOSE serialises the
     * version mint.
     *
     * **Cache-first (ADR-019/020).** The UI download-gates Edit on a COMPLETED
     * download, so the at-rest ciphertext envelope is almost always already in
     * [DownloadCacheStore]. We decrypt that local envelope directly and only
     * fall back to the network ([FileContentResolver.loadPlaintext], a fresh
     * S3 fetch) on a cache miss — realising the ADR's "edit directly from
     * cache" leg and avoiding a redundant re-download of a file the user just
     * downloaded.
     *
     * @return the decrypted temp file, or `null` if the item is missing from the
     *   cache or decryption/fetch failed (provider then reports the open as
     *   failed — no version is written).
     */
    suspend fun decryptToTemp(docId: String): File? = lockFor(docId).withLock {
        // Route through `cachedItem(...)` so a rename-or-cold-start race
        // benefits from the same one-shot refetch the `queryDocument` path
        // uses (device-test #14) — otherwise an editor opening for write
        // could observe null even after `queryDocument` succeeded on the
        // retry leg.
        val item = cachedItem(docId)
        if (item == null) {
            logger.warn(tag = TAG, message = "edit open: no cached item for $docId")
            return null
        }
        val versionId = item.currentVersionId
        if (versionId == null) {
            logger.warn(tag = TAG, message = "edit open: item $docId has no currentVersionId")
            return null
        }
        logger.info(
            tag = TAG,
            message = "edit open: docId=$docId versionId=$versionId name=${item.name} " +
                "mime=${item.mimeType} storedSize=${item.sizeBytes} (encrypted; plaintext derived from envelope)",
        )

        val plaintext = resolvePlaintext(docId, versionId) ?: return null
        // Diagnostic: the decrypted plaintext size (derived from the envelope).
        // We log the SIZE only — never the plaintext bytes (SEC).
        logger.info(
            tag = TAG,
            message = "edit open: decrypted ${plaintext.size} bytes for $docId",
        )

        val temp = editTempStore.tempFileFor(docId)
        try {
            withContext(dispatchers.io) {
                temp.parentFile?.mkdirs()
                temp.outputStream().use { it.write(plaintext) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(tag = TAG, message = "edit open: writing edit temp failed for $docId", throwable = e)
            editTempStore.wipe(temp)
            return null
        }
        // Pin the open-time versionId so [captureNewVersion] can supply it as
        // `baseVersionId` instead of re-reading `currentVersionId` from the
        // cache (which an SSE-driven update could have advanced mid-edit,
        // silently masking a multi-device conflict). See spec 007 / OCC.
        pinnedVersionIds[docId] = versionId
        temp
    }

    /**
     * Resolves the plaintext for `(docId, versionId)`, preferring the at-rest
     * ciphertext cache. Returns `null` (after logging, never the bytes) on any
     * failure so the caller fails the open.
     *
     *  1. **Cache hit:** decrypt the cached envelope locally via [FileDecryptor]
     *     — no network. This is the common path because Edit is download-gated.
     *  2. **Cache miss / corrupt cached envelope:** fall back to
     *     [FileContentResolver.loadPlaintext] (presigned-URL fetch + decrypt).
     *
     * A `VAULT_LOCKED` decrypt failure on the cached envelope is terminal (the
     * network path would hit the same locked vault), so we don't fall back on
     * it; a `MALFORMED_ENVELOPE` / `INTEGRITY` cache failure DOES fall back,
     * since a re-fetched envelope may be intact.
     */
    private suspend fun resolvePlaintext(
        docId: String,
        versionId: String,
    ): ByteArray? {
        val cached = downloadCacheStore.read(docId, versionId)
        if (cached != null) {
            try {
                return fileDecryptor.decrypt(docId, versionId, cached)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DecryptionException) {
                if (e.reason == DecryptionException.Reason.VAULT_LOCKED) {
                    logger.warn(tag = TAG, message = "edit open: vault locked decrypting cached envelope for $docId")
                    return null
                }
                // Corrupt/stale cached envelope — re-fetch from the network below.
                logger.warn(
                    tag = TAG,
                    message = "edit open: cached envelope unusable for $docId (${e.reason}); refetching",
                )
            }
        }

        return when (val r = fileContentResolver.loadPlaintext(docId, versionId)) {
            is Result.Success -> r.data
            is Result.Failure -> {
                logger.warn(tag = TAG, message = "edit open: decrypt/fetch failed for $docId (${r.error})")
                null
            }
        }
    }

    /**
     * CLOSE handler (write mode, no error): read the modified temp and mint the
     * next version of [docId] via the existing upload pipeline
     * (`upload(baseVersionId = currentVersionId)` — ADR-020), then securely wipe
     * the temp regardless of outcome. Serialised under the per-document lock.
     *
     * The temp is ALWAYS wiped here even on upload failure — leaving decrypted
     * plaintext on disk after the editing session is the worse outcome; a failed
     * upload can be retried by re-editing.
     */
    suspend fun captureNewVersion(docId: String) {
        lockFor(docId).withLock {
            val temp = editTempStore.tempFileFor(docId)
            // Single try/finally around the WHOLE body so the temp is ALWAYS
            // wiped — including the early-exit branches (temp gone, item
            // vanished). Leaving a decrypted plaintext temp on disk after the
            // editing session is a security leak (WARN-001), so the wipe must
            // never be skipped by a `return`. `wipe` no-ops when the file is
            // absent, so the temp-gone branch is safe too.
            try {
                if (!temp.exists()) {
                    logger.warn(tag = TAG, message = "edit close: temp gone for $docId, no version written")
                    return@withLock
                }
                val item = fileRepository.getCachedItem(docId)
                if (item?.currentVersionId == null) {
                    logger.warn(tag = TAG, message = "edit close: item $docId vanished, discarding edit")
                    return@withLock
                }
                // OCC baseVersionId is the version we DECRYPTED at edit-open
                // time, not what `currentVersionId` reads at close time. The
                // latter could have been advanced by SSE while the editor was
                // open and would silently mask a multi-device conflict — the
                // server's OCC check (`baseVersionId == file.currentVersionId`)
                // would pass on a stale base, overwriting the other device's
                // version. Falling back to `currentVersionId` only covers the
                // defensive case where no entry was pinned (no prior
                // [decryptToTemp] succeeded), which shouldn't happen on the
                // normal close-after-edit path. See spec 007.
                val baseVersionId = pinnedVersionIds[docId] ?: item.currentVersionId
                val source = FileSourceFile(
                    file = temp,
                    displayName = item.name,
                    mimeType = item.mimeType ?: DEFAULT_MIME,
                    dispatchers = dispatchers,
                )
                try {
                    when (
                        val r = uploadRepository.upload(
                            source = source,
                            parentId = item.parentId,
                            // OCC: pinned open-time versionId (#134) — detect a
                            // mid-edit conflict if SSE advanced currentVersionId
                            // between open and close.
                            baseVersionId = baseVersionId,
                            // ZK §10: a new version MUST be sealed against the
                            // file's EXISTING id (the server keeps it for an
                            // existing (owner,parent,name); only the version id
                            // changes). Generating a fresh fileId here would
                            // make the saved version undecryptable on the next
                            // open. Forward-port from 7b89ff4 on
                            // test/download-and-openwith.
                            existingFileId = item.id,
                        )
                    ) {
                        is Result.Success ->
                            logger.info(tag = TAG, message = "edit close: new version enqueued for $docId")
                        is Result.Failure ->
                            logger.warn(tag = TAG, message = "edit close: new-version upload failed for $docId (${r.error})")
                    }
                } finally {
                    source.close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(tag = TAG, message = "edit close: capture failed for $docId", throwable = e)
            } finally {
                editTempStore.wipe(temp)
            }
        }
    }

    /** Read-only / error CLOSE: no version, just wipe the temp. */
    fun discard(docId: String) {
        editTempStore.wipe(editTempStore.tempFileFor(docId))
    }

    private companion object {
        const val DEFAULT_MIME = "application/octet-stream"
        const val TAG = "ExternalEdit"
    }
}
