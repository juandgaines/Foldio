package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.DecryptionException
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.presentation.ExternalEditErrorSignal
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.FileContentResolver
import com.plcoding.foldio.core.database.EditEnvelopeDao
import com.plcoding.foldio.core.database.EditEnvelopeEntity
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.composeDocId
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import com.plcoding.foldio.upload.domain.PreservedTempDecoder
import com.plcoding.foldio.versioning.domain.Version
import com.plcoding.foldio.versioning.domain.VersionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock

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
    private val versionRepository: VersionRepository,
    private val downloadCacheStore: DownloadCacheStore,
    private val downloadDao: com.plcoding.foldio.core.database.DownloadDao,
    private val downloadRepository: DownloadRepository,
    private val networkObserver: NetworkObserver,
    private val fileDecryptor: FileDecryptor,
    private val fileContentResolver: FileContentResolver,
    private val backgroundUploadScheduler: BackgroundUploadScheduler,
    // Issue 1 — pending-local-edit priority on edit-open. A save made while
    // offline (or before its background upload completes) lives only as a
    // preserved ciphertext blob on the `pending_uploads` row; re-opening must
    // surface THAT edit, never the stale persistent-cache version.
    private val pendingUploads: PendingUploadQuery,
    private val preservedTempDecoder: PreservedTempDecoder,
    private val masterKeyVault: MasterKeyVault,
    private val editTempStore: EditTempStore,
    private val editEnvelopeCacheStore: EditEnvelopeCacheStore,
    private val editEnvelopeDao: EditEnvelopeDao,
    private val editEnvelopeSweeper: EditEnvelopeSweeper,
    // #323 review — raise the global "couldn't open for editing" snackbar when an
    // open fails on the SAF binder thread (Foldio backgrounded → no VM collecting).
    private val editErrorSignal: ExternalEditErrorSignal,
    // ADR-038 §4 — each served edit session gets a save-back key while the vault is
    // unlocked, so the save-back Worker never needs the master key.
    private val editKeyStore: ExternalEditKeyStore,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
    private val clock: Clock = Clock.System,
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

    // ── Multi-fd SAF session state (issue #220 — Markup/Photos/QuickEdit open
    // the SAME document with several OVERLAPPING `openDocument` descriptors per
    // editing session, NOT the clean sequential read→close→write→close the
    // original design assumed). Deciding capture-vs-discard on EACH fd close let
    // a read-fd's discard wipe the temp the write-fd's upload Worker still needed
    // (ENOENT) and let a re-open re-decrypt the ORIGINAL over the user's edit
    // (silent "unchanged version"). We now ref-count live descriptors and decide
    // ONCE, at the LAST close, via [onFdClose]. All compound reads/writes of
    // these two maps are guarded by [sessionMonitor]; they are plain HashMaps
    // (not Concurrent) precisely so increment-and-test stays atomic under that
    // monitor. Both reset on process death — a leaked count (editor crash after
    // open, before close) self-heals on restart; [EditTempStore.sweepOrphans]
    // reclaims any leaked plaintext temp.
    private val sessionMonitor = Any()
    private val openFdCounts = HashMap<String, Int>()
    private val sawCleanWrite = HashMap<String, Boolean>()
    // Issue 1 — docIds whose CURRENT open session was served from an UNSYNCED
    // offline edit ([tryServeUnsyncedOfflineEdit]). The edit temp is owned by the
    // still-queued save-back Worker, so a no-write close MUST NOT wipe it (else
    // the queued offline edit is destroyed and a re-open reverts to the stale
    // cache — the "second revisit loses the edit" bug). Guarded by [sessionMonitor].
    private val unsyncedOfflineServe = HashMap<String, Boolean>()

    /**
     * `true` while [docId] has a live open-edit pin (Phase J / issue #199).
     * Reads the same process-heap [pinnedVersionIds] map the OCC `baseVersionId`
     * flow maintains, so the proactive background refresh
     * ([com.plcoding.foldio.downloads.domain.OpenEditGuard]) can skip a file the
     * user currently has open in an external editor — preventing a refresh from
     * swapping the persistent cache out from under the session.
     */
    fun isPinned(docId: String): Boolean = pinnedVersionIds.containsKey(docId)

    private fun lockFor(docId: String): Mutex =
        docLocks.getOrPut(docId) { Mutex() }

    // Short one-way content fingerprint for the write-back diagnostic (issue
    // #220). Truncated SHA-256 — enough to tell "same bytes" from "different
    // bytes" in logcat without ever logging plaintext.
    private fun sha12(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
            .take(12)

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
     * Open-time metadata lookup that ALWAYS revalidates against the server
     * before reading `currentVersionId`. Used by [decryptToTemp] (and only
     * [decryptToTemp]) so the open-time `versionId` reflects whatever the
     * server most recently minted — including a v3 from a just-completed
     * restore whose Room upsert hasn't fanned out to the calling VM's Item
     * snapshot yet (#178).
     *
     * Distinct from [cachedItem]'s rename-race defence (#14, fix-8) on two
     * axes:
     *  - The rename-race defence only refetches on cache MISS — it trusts a
     *    cache hit. That's correct for the high-frequency `queryDocument`
     *    metadata path, but is exactly the trust that breaks #178 — restore
     *    mints a NEW `currentVersionId` while the row itself still exists
     *    locally, so the cache hit returns a stale current.
     *  - The rename-race defence keys on FILE existence; this keys on
     *    VERSION freshness.
     *
     * On a `refreshItem` failure we still fall back to the cached row so a
     * transient network blip doesn't immediately fail the open — the
     * downstream decrypt may still succeed if the cached version is the
     * current one. NOT_FOUND specifically returns `null`: the item is gone
     * (the server confirms it), so opening it for edit is incoherent.
     */
    private suspend fun freshItemForOpen(docId: String): Item? =
        when (val refreshed = fileRepository.refreshItem(docId)) {
            is Result.Success -> refreshed.data
            is Result.Failure -> {
                if (refreshed.error == DataError.Remote.NOT_FOUND) {
                    logger.warn(
                        tag = TAG,
                        message = "edit open: item $docId not found server-side after refresh — refusing to open",
                    )
                    null
                } else {
                    logger.info(
                        tag = TAG,
                        message = "edit open: refreshItem failed for $docId (${refreshed.error}) — " +
                            "falling back to cached row; decrypt may still succeed if cache is current",
                    )
                    fileRepository.getCachedItem(docId)
                }
            }
        }

    /**
     * Decrypts [docId]'s current version to its app-private no-backup edit temp
     * and returns the [File]. The per-document lock wraps ONLY the temp-file
     * write + `pinnedVersionIds` mutation — the true critical section — so a
     * second open can't observe a half-written temp. The network refresh
     * ([freshItemForOpen]) and plaintext resolution ([resolvePlaintext]) run
     * OUTSIDE the lock so a concurrent [captureNewVersion] for the same docId
     * doesn't block for the full server RTT + decrypt window (review
     * WARN-001). Precedent: `VersionRepositoryImpl:111-113` ("Network calls
     * run OUTSIDE the mutex — only the Room write window holds it.").
     *
     * **Server-confirmed currentVersionId at open-time (#178).** Uses
     * [freshItemForOpen] which ALWAYS refreshes the item before reading
     * `currentVersionId`, so a just-completed Restore (mid-flight Room upsert
     * + VM pagedItems snapshot still showing pre-restore version) never
     * leaks into the open path. The rename-race defence in [cachedItem]
     * (fix-8) only fires on cache miss — it can't defend a cache hit for a
     * stale version, which is exactly the #178 shape.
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
    suspend fun decryptToTemp(docId: String): File? {
        // ── Overlapping-fd reuse guard (issue #220). If another descriptor for
        // this doc is ALREADY open, the temp may already hold the bytes the
        // editor wrote back through that earlier fd. Re-decrypting the ORIGINAL
        // over it would silently revert the user's edit. Reuse the live temp
        // instead — but only if it still exists on disk (a prior read-fd close
        // may have legitimately wiped it in the strict sequential case, in which
        // case we DO want a fresh decrypt). `freshItemForOpen`/OCC-pin work runs
        // only on the FIRST open of a session; re-running it on a re-open could
        // advance the pin and mask a conflict.
        run {
            val alreadyOpen = synchronized(sessionMonitor) { (openFdCounts[docId] ?: 0) > 0 }
            if (alreadyOpen) {
                val existing = editTempStore.tempFileFor(docId)
                if (existing.exists()) {
                    synchronized(sessionMonitor) {
                        openFdCounts[docId] = (openFdCounts[docId] ?: 0) + 1
                    }
                    logger.info(
                        tag = TAG,
                        message = "edit open: reusing in-session temp for $docId (overlapping SAF fd)",
                    )
                    return existing
                }
            }
        }
        // Route through `freshItemForOpen(...)` so the open-time
        // `currentVersionId` is server-confirmed, not whatever Room (or the
        // VM's pagedItems snapshot) happens to hold at click time. This
        // closes the restore-then-edit race in #178: a Restore mints v3
        // server-side, the SSE upsert + VersionRepository.refreshItem both
        // race the user's Edit tap, and on a fast tap the Item snapshot the
        // VM passed to ExternalEditor.edit can still carry v2.
        //
        // The rename-race defence in `cachedItem(...)` (fix-8 / #14) is the
        // wrong tool here — it only refetches on cache MISS, but #178 is a
        // cache HIT for a STALE version. See KDoc on `freshItemForOpen`.
        //
        // Network calls (refreshItem, loadPlaintext) run OUTSIDE the
        // per-doc mutex (review WARN-001). Holding the lock across a
        // multi-second HTTP round-trip + decrypt would block a concurrent
        // [captureNewVersion] on the same docId for the full network +
        // decrypt window. Same precedent as VersionRepositoryImpl:111-113
        // — only the temp-file-write critical section needs the lock,
        // because that's the only piece whose ordering vs a concurrent
        // close must be serialised. Early-return paths (network failure,
        // NOT_FOUND, decrypt failure) all bail BEFORE acquiring the lock
        // so a concurrent close is never blocked on a path that's about
        // to fail anyway.
        val item = freshItemForOpen(docId)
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

        // Issue 1 — pending-local-edit priority. If an unresolved local edit is
        // queued (offline save, or its background upload hasn't completed), its
        // bytes live ONLY in the preserved `pending_uploads` ciphertext blob.
        // Re-opening must surface THAT edit, not the server/persistent-cache
        // version — and must NOT refresh the persistent cache forward (that
        // would discard the local edit). So this leg runs BEFORE the lazy pinned
        // refresh and BEFORE resolvePlaintext. We pin OCC against the pending
        // row's own baseVersionId so a re-save still conflicts against the
        // original base rather than silently overwriting. Vault locked / decode
        // failure / no pending row all fall through to the normal path.
        val pendingTemp = tryServePendingLocalEdit(docId, versionId)
        if (pendingTemp != null) return pendingTemp

        // ADR-026 §5 / Phase I — lazy refresh of pinned files. When the user
        // taps Edit on a pinned file AND we're online AND the server's
        // currentVersionId is newer than the persistent-cache pin, refresh
        // the persistent cache to the latest BEFORE decrypting. Matches the
        // industry "Available offline" UX (Dropbox / Drive / OneDrive):
        // pinned files always track the server's current version when
        // online. Stale-on-pin then only happens during offline windows —
        // which is the natural conflict-trigger entry point.
        val pinned = downloadDao.byFileId(docId)
        if (
            pinned != null &&
            pinned.versionId != versionId &&
            networkObserver.isConnected.value
        ) {
            logger.info(
                tag = TAG,
                message = "edit open: pinned $docId is at ${pinned.versionId} but server " +
                    "currentVersionId=$versionId — refreshing persistent cache",
            )
            // Best-effort: a refresh failure (transient network blip, server
            // 5xx) is non-fatal — we fall through to the normal cache-hit
            // path, which will surface either the old persistent bytes
            // (offline-clean) or fall to the warm/network legs.
            when (val r = downloadRepository.refreshDownload(docId, versionId)) {
                is Result.Success -> Unit
                is Result.Failure -> logger.warn(
                    tag = TAG,
                    message = "edit open: refreshDownload failed for $docId (${r.error}) — " +
                        "falling through to existing pin",
                )
            }
        }

        val plaintext = resolvePlaintext(docId, versionId) ?: return null
        // Diagnostic: the decrypted plaintext size (derived from the envelope).
        // We log the SIZE + a short content fingerprint (NOT the bytes) so a
        // write-back can be confirmed: if the temp's fingerprint at capture
        // equals this ORIGINAL fingerprint, the editor never wrote an edit
        // (issue #220 investigation). SEC: a truncated SHA-256 is one-way.
        logger.info(
            tag = TAG,
            message = "edit open: decrypted ${plaintext.size} bytes (sha=${sha12(plaintext)}) for $docId",
        )

        // Only the write + pin step holds the lock — that's the true
        // critical section. A concurrent [captureNewVersion] now blocks
        // for the IO write window only, not the full network RTT.
        return lockFor(docId).withLock {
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
                editKeyStore.delete(docId)
                return@withLock null
            }
            // Pin the open-time versionId so [captureNewVersion] can supply it as
            // `baseVersionId` instead of re-reading `currentVersionId` from the
            // cache (which an SSE-driven update could have advanced mid-edit,
            // silently masking a multi-device conflict). See spec 007 / OCC.
            //
            // **Fix-loop 1s — write-once-per-session invariant.** QuickEdit (and
            // other SAF editors) call `openDocument` MULTIPLE times per
            // editing session — once on initial display, once during the
            // write flow. If we re-pinned on every call (unconditional put),
            // an SSE-delivered V_new between calls would silently mutate the
            // pin → upload would use V_new as baseVersionId → server accepts
            // (V_new matches current) → no conflict surfaced → A's edit
            // gets silently overwritten by B. `putIfAbsent` enforces that
            // only the FIRST `decryptToTemp` per docId sets the pin; the
            // session must explicitly end via [captureNewVersion] or
            // [discard] (both `remove(docId)`) before the next session's
            // first call can take effect.
            pinnedVersionIds.putIfAbsent(docId, versionId)
            // Register this descriptor with the session ref-count (issue #220).
            // Paired 1:1 with the [onFdClose] decrement the provider fires from
            // the SAF close-listener. Only the success return increments — null
            // returns above never produce an fd, so they never produce a close.
            synchronized(sessionMonitor) {
                openFdCounts[docId] = (openFdCounts[docId] ?: 0) + 1
            }
            editKeyStore.ensureKey(docId)
            temp
        }
    }

    /**
     * Issue 1 / ADR-026 §6 — on re-open, serve the user's unresolved local edit
     * instead of the stale cache. Two cases:
     *  - post-`/uploads/initiate` (online): decrypt the preserved `pending_uploads`
     *    ciphertext; OCC base pins to the row's `baseVersionId` (→ [openTimeVersionId]
     *    when null, review MAJOR-001).
     *  - pre-initiate (offline, [tryServeUnsyncedOfflineEdit]): no row exists yet,
     *    but the save-back Worker is still queued and the edited plaintext is in the
     *    edit temp — serve it directly.
     * Returns `null` (fall through to the normal path) when no unresolved edit /
     * DAO error / locked vault / decode failure / temp-write failure.
     */
    private suspend fun tryServePendingLocalEdit(docId: String, openTimeVersionId: String): File? {
        val row = try {
            pendingUploads.findByFileId(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(
                tag = TAG,
                message = "tryServePendingLocalEdit: findByFileId threw for $docId — " +
                    "falling through to normal path",
                throwable = e,
            )
            null
        }
        // Offline / pre-initiate: no pending_uploads row exists until the save-back
        // reaches /uploads/initiate (needs network). If a save-back Worker is still
        // queued, the edited plaintext lives in the edit temp — serve THAT.
        if (row == null) return tryServeUnsyncedOfflineEdit(docId, openTimeVersionId)
        // Foreground key only — same vault [DefaultFileDecryptor] reads. Locked
        // vault → fall through; we never fail the open on a missing key.
        val masterKey = masterKeyVault.get() ?: run {
            logger.info(
                tag = TAG,
                message = "edit open: pending local edit for $docId but vault locked — " +
                    "falling through to normal path",
            )
            return null
        }
        val plaintext = preservedTempDecoder.decryptPreservedTemp(row, masterKey)
        if (plaintext == null) {
            logger.warn(
                tag = TAG,
                message = "edit open: pending-edit decode returned null for $docId " +
                    "(missing/corrupt/wrong-key) — falling through to normal path",
            )
            return null
        }
        logger.info(
            tag = TAG,
            message = "edit open: serving pending local edit (${plaintext.size} bytes, " +
                "sha=${sha12(plaintext)}) for $docId; pinning OCC base=" +
                "${row.baseVersionId ?: openTimeVersionId}",
        )
        // Same lock/write critical section + pin + fd-count increment as the
        // normal success path, so a concurrent close/open is serialised
        // identically and captureNewVersion finds the right OCC base.
        return lockFor(docId).withLock {
            val temp = editTempStore.tempFileFor(docId)
            try {
                withContext(dispatchers.io) {
                    temp.parentFile?.mkdirs()
                    temp.outputStream().use { it.write(plaintext) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(
                    tag = TAG,
                    message = "edit open: writing pending-edit temp failed for $docId",
                    throwable = e,
                )
                editTempStore.wipe(temp)
                editKeyStore.delete(docId)
                return@withLock null
            }
            // Pin so a re-save conflicts against the ORIGINAL base: the pending
            // row's baseVersionId when set, else the server-confirmed open-time
            // version (MAJOR-001 — never leave the pin unset, which would let
            // captureNewVersion fall back to an SSE-advanced close-time current
            // and silently overwrite another device's version). putIfAbsent
            // enforces the once-per-session invariant exactly as the normal leg
            // (fix-loop 1s).
            pinnedVersionIds.putIfAbsent(docId, row.baseVersionId ?: openTimeVersionId)
            synchronized(sessionMonitor) {
                openFdCounts[docId] = (openFdCounts[docId] ?: 0) + 1
            }
            editKeyStore.ensureKey(docId)
            temp
        }
    }

    /**
     * Issue 1 (offline) — serve an unresolved local edit that has NOT reached
     * `/uploads/initiate` yet (so there is no `pending_uploads` row), e.g. a save
     * made offline. The save-back Worker is still queued ([hasPendingExternalEditUpload])
     * and the edited PLAINTEXT is sitting in the edit temp; we reuse it verbatim
     * so re-opening shows the local edit, never the stale cache/server version.
     *
     * OCC base pins to [openTimeVersionId] (the version the offline edit was made
     * from) so a re-save still conflicts against it. Returns `null` (fall through)
     * when no save-back is queued, the temp is gone, or the query throws.
     */
    private suspend fun tryServeUnsyncedOfflineEdit(
        docId: String,
        openTimeVersionId: String,
    ): File? {
        val hasPendingEdit = try {
            backgroundUploadScheduler.hasPendingExternalEditUpload(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "hasPendingExternalEditUpload threw for $docId", throwable = e)
            false
        }
        if (!hasPendingEdit) return null
        val temp = editTempStore.tempFileFor(docId)
        if (!temp.exists()) return null
        logger.info(
            tag = TAG,
            message = "edit open: serving UNSYNCED offline edit from temp for $docId " +
                "(save-back still queued); pinning OCC base=$openTimeVersionId",
        )
        return lockFor(docId).withLock {
            // The temp already holds the edited plaintext — reuse it verbatim
            // (no decrypt, no overwrite). Pin + fd-count exactly as the other legs,
            // and mark this session so a no-write close preserves (not wipes) the
            // Worker-owned temp.
            pinnedVersionIds.putIfAbsent(docId, openTimeVersionId)
            synchronized(sessionMonitor) {
                openFdCounts[docId] = (openFdCounts[docId] ?: 0) + 1
                unsyncedOfflineServe[docId] = true
            }
            // A save-back queued with no (or a dead) key is waiting for exactly this.
            editKeyStore.ensureKey(docId)
            temp
        }
    }

    /**
     * Resolves the plaintext for `(docId, versionId)`, preferring the at-rest
     * ciphertext cache. Returns `null` (after logging, never the bytes) on any
     * failure so the caller fails the open.
     *
     *  1. **Cache hit:** decrypt the cached envelope locally via [FileDecryptor]
     *     using the per-version `wrappedDek` persisted on the `downloads` row
     *     (ADR-023) — no network. This is the common path because Edit is
     *     download-gated.
     *  2. **Cache miss / corrupt cached envelope / row missing the wrap (legacy
     *     pre-v9 row, see [Migration_8_9] — default-empty `wrappedDek`):** fall
     *     back to [FileContentResolver.loadPlaintext] (presigned-URL fetch +
     *     decrypt), which now returns `wrappedDek` from the download-url
     *     response (ADR-023).
     *
     * A `VAULT_LOCKED` decrypt failure on the cached envelope is terminal (the
     * network path would hit the same locked vault), so we don't fall back on
     * it; a `MALFORMED_ENVELOPE` / `INTEGRITY` cache failure DOES fall back,
     * since a re-fetched envelope may be intact.
     *
     * Closes issue #188 — the per-version DEK migration (PR #186) had
     * temporarily disabled this shortcut because `wrappedDek` was not yet
     * persisted on the cached row. With the v8→v9 migration adding the
     * `wrappedDek` column and [DownloadRepositoryImpl] persisting it on the
     * COMPLETED upsert, the offline cache-hit path is whole again.
     *
     * Defense-in-depth: a within-user DEK substitution at the cache layer
     * (an attacker swapping a different version's `wrappedDek` onto this row)
     * is detected at chunk decrypt time — the AEAD tag on each chunk fails to
     * validate under a DEK that wasn't used to seal the ciphertext. The
     * resulting [DecryptionException(INTEGRITY)] propagates here as an
     * un-handled throw (we don't try/catch the cache-hit decrypt — same
     * contract as the loadPlaintext path which lets [DecryptionException]
     * surface to the caller of [decryptToTemp]).
     */
    private suspend fun resolvePlaintext(
        docId: String,
        versionId: String,
    ): ByteArray? {
        // 1. Persistent cache-hit shortcut: if the at-rest ciphertext AND the
        //    per-version wrappedDek are both present locally (user
        //    explicitly Downloaded this file), decrypt offline. No network.
        //    This leg is authoritative because the row signals "user wants
        //    this kept" (ADR-026 §2 cache-hit precedence: persistent first).
        val cacheRow = downloadDao.byFileId(docId)
        if (cacheRow != null &&
            cacheRow.versionId == versionId &&
            cacheRow.wrappedDek.isNotEmpty()
        ) {
            val ciphertext = downloadCacheStore.read(docId, versionId)
            if (ciphertext != null) {
                when (val r = tryDecrypt(docId, versionId, cacheRow.wrappedDek, ciphertext)) {
                    is DecryptOutcome.Success -> return r.plaintext
                    DecryptOutcome.Terminal -> {
                        editErrorSignal.raiseOpenFailed()
                        return null
                    }
                    DecryptOutcome.FallThrough -> Unit
                }
            }
        }

        // 2. Warm cache leg (ADR-026 §2 precedence #2): if a recent Edit-open
        //    of this exact `(fileId, versionId)` populated the warm cache,
        //    decrypt locally and touch lastAccessedAt. Same fall-through
        //    posture as the persistent leg.
        val warmRow = editEnvelopeDao.byFileVersion(docId, versionId)
        if (warmRow != null && warmRow.wrappedDek.isNotEmpty()) {
            val warmCiphertext = editEnvelopeCacheStore.read(docId, versionId)
            if (warmCiphertext != null) {
                when (val r = tryDecrypt(docId, versionId, warmRow.wrappedDek, warmCiphertext)) {
                    is DecryptOutcome.Success -> {
                        // Touch + opportunistic sweep are best-effort
                        // side-effects — don't fail the open if Room
                        // hiccups.
                        applicationScope.launch(dispatchers.io + NonCancellable) {
                            try {
                                editEnvelopeDao.touchLastAccessed(
                                    fileId = docId,
                                    versionId = versionId,
                                    now = clock.now().toEpochMilliseconds(),
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                logger.warn(
                                    tag = TAG,
                                    message = "warm-cache touchLastAccessed failed for " +
                                        "$docId/$versionId",
                                    throwable = e,
                                )
                            }
                        }
                        return r.plaintext
                    }
                    DecryptOutcome.Terminal -> {
                        editErrorSignal.raiseOpenFailed()
                        return null
                    }
                    DecryptOutcome.FallThrough -> Unit
                }
            }
        }

        // 3. Network leg (ADR-026 §2 precedence #3). `loadEnvelopeAndPlaintext`
        //    returns the ciphertext + wrappedDek + plaintext so we can
        //    populate the warm cache as a side-effect on success.
        return when (val r = fileContentResolver.loadEnvelopeAndPlaintext(docId, versionId)) {
            is Result.Success -> {
                writeWarmCache(docId, versionId, r.data.ciphertext, r.data.wrappedDek)
                r.data.plaintext
            }
            is Result.Failure -> {
                logger.warn(tag = TAG, message = "edit open: decrypt/fetch failed for $docId (${r.error})")
                // #323 — the open happens while Foldio is backgrounded, so surface
                // the failure via the global signal (no VM is collecting here).
                editErrorSignal.raiseOpenFailed()
                null
            }
        }
    }

    /**
     * Side-effect: write the network-fetched envelope to the warm cache so
     * the next Edit-open of the same `(fileId, versionId)` (and the offline-
     * edit-with-conflict path) is offline-capable.
     *
     * Runs on [applicationScope] so a SAF binder cancellation racing the
     * write doesn't abort the populate. `NonCancellable` inside guarantees
     * the Room upsert + file write commit together even under scope cancel.
     *
     * Failures are logged but never propagated — the resolve already
     * succeeded; a half-failed populate just means the next open falls
     * through to network again (the sweeper's orphan pass cleans up any
     * mismatch).
     */
    private fun writeWarmCache(
        fileId: String,
        versionId: String,
        ciphertext: ByteArray,
        wrappedDek: String,
    ) {
        applicationScope.launch(dispatchers.io) {
            withContext(NonCancellable) {
                try {
                    editEnvelopeCacheStore.write(fileId, versionId, ciphertext)
                    val now = clock.now().toEpochMilliseconds()
                    editEnvelopeDao.upsert(
                        EditEnvelopeEntity(
                            fileId = fileId,
                            versionId = versionId,
                            wrappedDek = wrappedDek,
                            byteSize = ciphertext.size.toLong(),
                            lastAccessedAt = now,
                            createdAt = now,
                        ),
                    )
                    // Opportunistic post-write sweep (ADR-026 §7, trigger
                    // #3) — fire-and-forget; cheap if we're under budget.
                    editEnvelopeSweeper.maybeSweepIfOverBudget()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    logger.warn(
                        tag = TAG,
                        message = "warm-cache populate failed for $fileId/$versionId",
                        throwable = e,
                    )
                }
            }
        }
    }

    /**
     * Outcome of a single cache-hit decrypt attempt:
     *
     *  - [Success] — plaintext is ready; caller returns it.
     *  - [Terminal] — VAULT_LOCKED. The next leg would hit the same locked
     *    vault, so [resolvePlaintext] returns null without falling through.
     *  - [FallThrough] — MALFORMED_ENVELOPE / INTEGRITY. The bytes or DEK
     *    may be locally corrupt; the caller SHOULD try the next leg.
     *
     * Modelled as a sealed return type (not a flag) so concurrent
     * [resolvePlaintext] calls for different docIds never race a shared
     * field — `resolvePlaintext` is intentionally invoked OUTSIDE the
     * per-doc Mutex (see [decryptToTemp]'s KDoc).
     */
    private sealed interface DecryptOutcome {
        data class Success(val plaintext: ByteArray) : DecryptOutcome
        data object Terminal : DecryptOutcome
        data object FallThrough : DecryptOutcome
    }

    /** Single point where the per-leg decrypt happens. See [DecryptOutcome]. */
    private suspend fun tryDecrypt(
        docId: String,
        versionId: String,
        wrappedDek: String,
        ciphertext: ByteArray,
    ): DecryptOutcome = try {
        DecryptOutcome.Success(
            fileDecryptor.decrypt(
                fileId = docId,
                versionId = versionId,
                wrappedDek = wrappedDek,
                ciphertext = ciphertext,
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: DecryptionException) {
        if (e.reason == DecryptionException.Reason.VAULT_LOCKED) {
            logger.warn(
                tag = TAG,
                message = "edit open: cache-hit decrypt VAULT_LOCKED for $docId — terminal",
            )
            DecryptOutcome.Terminal
        } else {
            logger.warn(
                tag = TAG,
                message = "edit open: cache-hit decrypt failed reason=${e.reason} " +
                    "for $docId — falling back to next leg",
            )
            DecryptOutcome.FallThrough
        }
    }

    /**
     * CLOSE handler (write mode, no error): hand the edit save-back to
     * [ExternalEditUploadWorker] via [BackgroundUploadScheduler] so the
     * encrypt+initiate pass runs OFF the SAF callback thread and the
     * `pending_uploads` row surfaces in the Sync feed as soon as initiate
     * completes (#10).
     *
     * Why the Worker not `uploadRepository.upload(...)`:
     *  - The SAF close callback runs on an `applicationScope.launch(dispatchers.io)`
     *    that dies with the host process. If the user backgrounds the app
     *    mid-encryption, the upload never reaches `/uploads/initiate` and the
     *    Sync feed never sees the row.
     *  - The Worker survives process death and ships the encrypt pass +
     *    initiate even if the editor's host process is reclaimed.
     *
     * The Worker OWNS the temp wipe. This method must NOT wipe the temp on the
     * happy path — the Worker reads `tempFile` to encrypt; wiping it here
     * would race the Worker. The wipe still runs locally on the early-exit
     * branches (temp gone before enqueue, item vanished) where no Worker is
     * enqueued.
     */
    suspend fun captureNewVersion(docId: String) {
        lockFor(docId).withLock {
            val temp = editTempStore.tempFileFor(docId)
            if (!temp.exists()) {
                logger.warn(tag = TAG, message = "edit close: temp gone for $docId, no version written")
                return@withLock
            }
            // Diagnostic (issue #220): fingerprint the bytes we are about to
            // upload. Compare against the "edit open: decrypted … sha=…" line —
            // an EQUAL sha proves the external editor wrote NOTHING back (the
            // temp still holds the original), so the "new version" is a no-op
            // duplicate. A DIFFERENT sha proves the user's edit is captured.
            runCatching { temp.readBytes() }.getOrNull()?.let { bytes ->
                logger.info(
                    tag = TAG,
                    message = "edit close: uploading ${bytes.size} bytes (sha=${sha12(bytes)}) for $docId",
                )
            }
            val item = fileRepository.getCachedItem(docId)
            if (item?.currentVersionId == null) {
                logger.warn(tag = TAG, message = "edit close: item $docId vanished, discarding edit")
                // Item resolution failed before any Worker enqueue — wipe
                // locally so the plaintext doesn't linger past the session.
                editTempStore.wipe(temp)
                editKeyStore.delete(docId)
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
            //
            // **Fix-loop 1s** — `.remove(docId)` instead of `[docId]` so the
            // pin clears at session end. Pairs with the `putIfAbsent` in
            // [decryptToTemp]: a fresh session's first SAF re-open will
            // then re-pin to the (potentially advanced) currentVersionId.
            // Without this clear, the pin would survive across sessions
            // and `putIfAbsent` would block legitimate re-pinning.
            val pinnedBase = pinnedVersionIds.remove(docId)
            val baseVersionId = pinnedBase ?: item.currentVersionId
            // ADR-026 §6 / Phase G — race-window diagnostic. Logs both the
            // OPEN-time pinned versionId AND the close-time currentVersionId
            // so a future stale-base mismatch ("uploaded as old version
            // base") can be debugged from logcat in seconds.
            logger.info(
                tag = TAG,
                message = "edit close: docId=$docId pinned=$pinnedBase " +
                    "currentAtClose=${item.currentVersionId} → baseVersionId=$baseVersionId",
            )
            try {
                backgroundUploadScheduler.enqueueExternalEditUpload(
                    existingFileId = item.id,
                    tempFilePath = temp.absolutePath,
                    baseVersionId = baseVersionId,
                )
                logger.info(
                    tag = TAG,
                    message = "edit close: enqueued ExternalEditUploadWorker for $docId",
                )
            } catch (e: CancellationException) {
                // Cancellation BEFORE the enqueue lands means no Worker will
                // own the wipe — clean up here to avoid leaving plaintext.
                editTempStore.wipe(temp)
                withContext(NonCancellable) { editKeyStore.delete(docId) }
                throw e
            } catch (e: Throwable) {
                logger.warn(
                    tag = TAG,
                    message = "edit close: scheduler enqueue failed for $docId — wiping temp",
                    throwable = e,
                )
                editTempStore.wipe(temp)
                editKeyStore.delete(docId)
            }
        }
    }

    /**
     * Read-only / error CLOSE: wipe the temp, **leave the pin alone**.
     *
     * **Fix-loop 1t — pin lifecycle decoupled from SAF fd lifecycle.**
     * SAF editors (QuickEdit, Acode, etc.) emit TWO `openDocument`
     * calls per editing session:
     *  - fd#1 at editor display time — `mode = "r"` (read-only)
     *  - fd#2 at save flow time — `mode = "rwt"` (write + truncate)
     *
     * Each fd gets its own [ParcelFileDescriptor.OnCloseListener].
     * `FoldioDocumentsProvider` routes the read-mode close-listener
     * here (`writable=false → discard(docId)`) and the write-mode
     * close-listener to [captureNewVersion] (`writable=true`). The
     * read-mode close fires FIRST (when QuickEdit releases fd#1 just
     * before opening fd#2 for write).
     *
     * Fix-loop 1s called `pinnedVersionIds.remove(docId)` here. That
     * meant fd#1's close wiped the open-time pin BEFORE fd#2's
     * [captureNewVersion] could read it. captureNewVersion then fell
     * back to `item.currentVersionId` — which may have advanced via
     * SSE to V_new — silently masking the multi-device conflict.
     *
     * The pin is now cleared ONLY by [captureNewVersion] on the
     * upload-enqueue success path — the only event that semantically
     * ends the editing intent. If the user truly abandons the session
     * (kill editor, no save), the pin survives until the next
     * [captureNewVersion] for this docId OR process death (the
     * `ConcurrentHashMap` is JVM-heap; restart resets it).
     *
     * A stale pin across abandoned sessions is **harmless**: a future
     * save uses the old V_pre as `baseVersionId`; the server
     * (potentially at V_new via other devices) returns 409; the
     * conflict UI surfaces; the user picks Keep Mine / Use Server /
     * Keep Both — never silent overwrite. Cautious-behavior is the
     * correct regression direction.
     */
    fun discard(docId: String) {
        editTempStore.wipe(editTempStore.tempFileFor(docId))
        deleteKeyUnlessReopened(docId)
        // Clear the OCC pin at session end too — symmetric with the
        // `pinnedVersionIds.remove(docId)` on the capture path (~line 675).
        // Without this, a close WITHOUT a clean write (view-only open, or an
        // editor opened then dismissed) leaves the pin set until process death.
        // That's harmless for OCC (no capture happens) but Phase J's
        // [com.plcoding.foldio.downloads.data.AndroidOpenEditGuard] reads this
        // map as "is the file open for edit RIGHT NOW", so a lingering pin makes
        // every proactive background refresh for the file `SKIP (open for edit)`
        // forever — i.e. merely VIEWING a pinned file would silently disable its
        // auto-refresh until app restart (#199). `discard` is only invoked on the
        // last-descriptor, no-capture close (see [onFdClose]), so the session is
        // genuinely over and a later re-open re-pins via `putIfAbsent`.
        pinnedVersionIds.remove(docId)
    }

    /**
     * Drops [docId]'s save-back key after a no-capture close. Async because [discard]
     * runs on the SAF close thread; skipped if a new session already re-opened the doc
     * (its serve path holds the same lock and would otherwise lose its key).
     */
    private fun deleteKeyUnlessReopened(docId: String) {
        applicationScope.launch(dispatchers.io) {
            lockFor(docId).withLock {
                val reopened = synchronized(sessionMonitor) { (openFdCounts[docId] ?: 0) > 0 }
                if (!reopened) editKeyStore.delete(docId)
            }
        }
    }

    /**
     * Single SAF close-listener entry point (issue #220 — Markup / Google Photos
     * multi-descriptor race). REPLACES the provider's old per-fd "write →
     * [captureNewVersion], else → [discard]" routing.
     *
     * SAF editors open the document with MULTIPLE overlapping descriptors per
     * editing session (display fd, write fd, thumbnail fd, …), and they close in
     * no guaranteed order. The old per-fd routing then:
     *  - let a read-fd's [discard] wipe the temp WHILE the write-fd's
     *    [ExternalEditUploadWorker] was still reading it → `FileNotFoundException`
     *    / `ENOENT`, save-back FAILURE; and
     *  - paired with a re-opening fd re-running [decryptToTemp], let the ORIGINAL
     *    plaintext be written back over the user's just-saved edit → a new
     *    version that is byte-identical to the base ("edit didn't upload").
     *
     * Now we ref-count live descriptors and act EXACTLY ONCE — when the LAST
     * descriptor closes — capturing a new version iff ANY clean writable close
     * happened during the whole session, else discarding. Intermediate closes do
     * nothing, so no discard can race a pending capture and no re-open clobbers
     * an in-progress edit (see the reuse guard in [decryptToTemp]).
     *
     * `synchronized(sessionMonitor)` makes decrement-and-decide atomic against a
     * concurrent open's increment. The [captureNewVersion] launch and [discard]
     * run OUTSIDE the monitor (they take the per-doc [Mutex] / touch disk).
     *
     * @return `true` if this close kicked off a new-version capture, so the
     *   provider can fire its SAF `notifyChange`. Read-only / discarded sessions
     *   and non-final closes return `false`.
     */
    fun onFdClose(
        docId: String,
        writable: Boolean,
        hadError: Boolean,
        isPastVersion: Boolean,
    ): Boolean {
        if (hadError) {
            logger.warn(tag = TAG, message = "openDocument close-with-error for $docId")
        }
        // A past-version (View/Download) docId is immutable and read-only — it
        // can never capture, even if the editor mode somehow carried 'w'.
        val cleanWrite = writable && !hadError && !isPastVersion
        val lastClose: Boolean
        val shouldCapture: Boolean
        val wasUnsyncedServe: Boolean
        synchronized(sessionMonitor) {
            if (cleanWrite) sawCleanWrite[docId] = true
            // `?: 1` defends the past-version path (its opens don't increment the
            // counter): a lone close then resolves to 0 → treated as last close →
            // discard, preserving the original read-only-close semantics.
            val remaining = ((openFdCounts[docId] ?: 1) - 1).coerceAtLeast(0)
            if (remaining == 0) {
                openFdCounts.remove(docId)
                shouldCapture = sawCleanWrite.remove(docId) == true
                wasUnsyncedServe = unsyncedOfflineServe.remove(docId) == true
                lastClose = true
            } else {
                openFdCounts[docId] = remaining
                shouldCapture = false
                wasUnsyncedServe = false
                lastClose = false
            }
        }
        if (!lastClose) return false
        if (shouldCapture) {
            // Fire-and-forget on the app scope (IO) so the binder/close thread is
            // released immediately rather than pinned for the upload pipeline.
            applicationScope.launch(dispatchers.io) { captureNewVersion(docId) }
            return true
        }
        if (wasUnsyncedServe) {
            // Issue 1 — the session re-opened an UNSYNCED offline edit and closed
            // WITHOUT a new write. The edit temp belongs to the still-queued
            // save-back Worker, so we must NOT wipe it (that destroyed the queued
            // edit → second re-open reverted to the stale cache). Clear the OCC pin
            // (symmetric with discard) but leave the temp for the Worker.
            logger.info(
                tag = TAG,
                message = "fd close: preserving unsynced offline-edit temp for $docId " +
                    "(save-back still queued; no-write close)",
            )
            pinnedVersionIds.remove(docId)
            return false
        }
        discard(docId)
        return false
    }

    /**
     * Past-version metadata for [FoldioDocumentsProvider.queryDocument] when the
     * SAF docId encodes an explicit `versionId` (W5' preview pivot — #165 /
     * #172). Returns the version's plaintext size so the SAF cursor reports
     * the cleartext byte count to the viewer, not the encrypted envelope
     * size on the parent `Item`.
     *
     * Cache-first via `versionRepository.getCachedVersions(fileId)`: the
     * `FileVersionsScreen` that surfaces the View/Download row already hydrated
     * the version list before the user tapped, so the lookup is a Room read on
     * the happy path. Returns `null` on a miss — provider falls back to the
     * parent Item's size, which is acceptable since [openDocument] decrypts
     * via [decryptToTempForVersion] regardless of the cursor size.
     */
    suspend fun cachedVersion(fileId: String, versionId: String): Version? =
        versionRepository.getCachedVersions(fileId).firstOrNull { it.id == versionId }

    /**
     * Past-version decrypt entry point used by [FoldioDocumentsProvider.openDocument]
     * when the SAF docId encodes an explicit `versionId` (W5' preview pivot —
     * #165 / #172). Distinct from [decryptToTemp]:
     *
     *  - **No `freshItemForOpen` server-confirm.** Past versions are immutable
     *    on the server (#178 restore-race doesn't apply); we trust the caller's
     *    `versionId`.
     *  - **No pinning into `pinnedVersionIds`.** View/Download is read-only —
     *    there is no OCC `baseVersionId` for a future close, because no close
     *    will mint a new version (provider's `MODE_READ_ONLY` open hits its
     *    discard branch).
     *  - **Per-version temp file.** Uses the `"$fileId#$versionId"` docId
     *    (sanitised) so a concurrent View of v1 and Edit of the current
     *    version don't collide on the same temp.
     *
     * Re-uses [resolvePlaintext], which already keys cache hits on
     * `(fileId, versionId)` — past versions miss the cache (only the current
     * download is cached) and fall through to the network leg via
     * [FileContentResolver.loadPlaintext], which fetches the per-version
     * download URL + per-version `wrappedDek` from the server (ADR-023).
     */
    suspend fun decryptToTempForVersion(fileId: String, versionId: String): File? {
        // Item lookup is for the display-name log line + the cache key — not
        // version-specific (Item is file-scope). If the row is missing we can
        // still proceed: resolvePlaintext goes through the network leg which
        // doesn't depend on a local Item row.
        val item = fileRepository.getCachedItem(fileId)
        logger.info(
            tag = TAG,
            message = "view open: fileId=$fileId versionId=$versionId " +
                "name=${item?.name ?: "<unknown>"} mime=${item?.mimeType ?: "<unknown>"}",
        )

        val plaintext = resolvePlaintext(fileId, versionId) ?: return null
        logger.info(
            tag = TAG,
            message = "view open: decrypted ${plaintext.size} bytes for $fileId@$versionId",
        )

        // Per-version temp file keyed on the composite docId so a concurrent
        // Edit of the current version doesn't share a path with a View of a
        // past version. Lock is per-docId for the same reason — different
        // docIds get different locks.
        val docId = composeDocId(fileId, versionId)
        return lockFor(docId).withLock {
            val temp = editTempStore.tempFileFor(docId)
            try {
                withContext(dispatchers.io) {
                    temp.parentFile?.mkdirs()
                    temp.outputStream().use { it.write(plaintext) }
                }
                temp
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(
                    tag = TAG,
                    message = "view open: writing view temp failed for $fileId@$versionId",
                    throwable = e,
                )
                editTempStore.wipe(temp)
                null
            }
        }
    }

    // region SAF binder-thread blocking entry points
    //
    // The `*Blocking` variants below exist exclusively for
    // [FoldioDocumentsProvider], whose `query*` / `openDocument` callbacks are
    // synchronous by Android SAF contract (the OS expects a `Cursor` /
    // `ParcelFileDescriptor` returned from the same call frame — there is no
    // suspend SAF surface). They run on a SAF binder thread, never the main
    // thread, and concentrate the unavoidable `runBlocking` into ONE deliberate
    // API surface so the provider itself stays `runBlocking`-free. See
    // `docs/deviations/005-saf-binder-thread-blocking.md` for the architectural
    // justification.
    //
    // Each variant dispatches its suspend body onto `dispatchers.io` so any
    // I/O (Room reads, network calls inside `freshItemForOpen`, decrypt) does
    // not pin the binder thread on a main-thread-equivalent dispatcher — the
    // binder thread blocks on the join, but the actual work runs on IO.
    // Timeouts inside the coordinator (HTTP RTT, Room reads) bound the wait;
    // an unbounded I/O stall is the architectural risk this deviation accepts.

    /** SAF binder-thread entry point for [cachedItem]. */
    @Suppress("BlockingMethodInNonBlockingContext")
    fun cachedItemBlocking(docId: String): Item? =
        runBlocking(dispatchers.io) { cachedItem(docId) }

    /** SAF binder-thread entry point for [cachedVersion]. */
    @Suppress("BlockingMethodInNonBlockingContext")
    fun cachedVersionBlocking(fileId: String, versionId: String): Version? =
        runBlocking(dispatchers.io) { cachedVersion(fileId, versionId) }

    /** SAF binder-thread entry point for [decryptToTemp]. */
    @Suppress("BlockingMethodInNonBlockingContext")
    fun decryptToTempBlocking(docId: String): File? =
        runBlocking(dispatchers.io) { decryptToTemp(docId) }

    /** SAF binder-thread entry point for [decryptToTempForVersion]. */
    @Suppress("BlockingMethodInNonBlockingContext")
    fun decryptToTempForVersionBlocking(fileId: String, versionId: String): File? =
        runBlocking(dispatchers.io) { decryptToTempForVersion(fileId, versionId) }
    // endregion

    private companion object {
        const val TAG = "ExternalEdit"
    }
}
