package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import kotlinx.coroutines.CancellationException

/**
 * Bridges item-lifecycle changes (SSE-driven) onto the warm-cache
 * (`EditEnvelopeCacheStore` + `edit_envelope_cache` Room table) so warm
 * entries don't linger past the items they cache (ADR-026 §7 — item-
 * lifecycle cleanup contract).
 *
 * Sibling to [com.plcoding.foldio.downloads.data.DownloadsAligner], which
 * does the same for the persistent cache. The two aligners are called
 * back-to-back from `SyncEventDispatcher` so both caches stay aligned
 * with the canonical item state from the same SSE handler.
 *
 * ## Why this exists
 *
 * Without this aligner the warm cache only cleans up via:
 *  - Internal orphan sweep (file ↔ Room row consistency inside the warm
 *    cache layer) — does NOT cross-check the items table.
 *  - TTL (15 days) / adaptive-budget LRU.
 *  - Settings → Clear cache.
 *
 * So a server-deleted file's warm entry would sit there for up to 15 days
 * eating into the 200 MB budget. The persistent cache already follows the
 * "drop on ITEM_DELETED" contract via `DownloadsAligner`; warm should too.
 *
 * ## Why per-aligner instead of one combined class
 *
 * The two caches have disjoint lifetimes + disjoint storage (filesDir vs
 * cacheDir), and adding warm-cache cleanup to `DownloadsAligner` would
 * pull warm-cache types into the downloads feature's domain. Keeping the
 * aligners parallel + cohesive matches the parallel cache-store /
 * Room-entity / repository split that ADR-026 §1 already established.
 *
 * ## Failure model
 *
 * Both methods are idempotent best-effort. A failure here doesn't block
 * the SSE handler from continuing — the next sweep pass will reap any
 * orphans we miss.
 */
internal class EditEnvelopeAligner(
    private val cacheStore: EditEnvelopeCacheStore,
    private val dao: EditEnvelopeDao,
    private val logger: FoldioLogger,
) {

    /**
     * Server confirmed deletion of the item — drop every warm-cache entry
     * for this fileId across all versions. Called from
     * `SyncEventDispatcher` next to `DownloadsAligner.onItemDeleted`.
     *
     * Idempotent: no-op when nothing is cached.
     */
    suspend fun onItemDeleted(itemId: String) {
        try {
            dao.deleteByFileId(itemId)
            cacheStore.deleteByFileId(itemId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(
                tag = TAG,
                message = "onItemDeleted failed for $itemId",
                throwable = e,
            )
        }
    }

    /**
     * Server confirmed a new version of [fileId] — drop warm-cache
     * entries for any other versionId of the same file. The current
     * version's warm entry (if any) survives so the next Edit-open can
     * short-circuit to the cache hit; older entries are dead weight
     * because the editor always pins open-time `currentVersionId` and
     * past-version View goes through the network leg.
     *
     * Idempotent: a no-op when nothing cached for this fileId or when
     * the only cached entry already matches [currentVersionId].
     */
    suspend fun onItemVersionAdvanced(fileId: String, currentVersionId: String) {
        if (currentVersionId.isBlank()) return
        try {
            // List then delete-by-fileId-and-versionId rather than one
            // `DELETE … WHERE versionId != …` so we can ALSO drop the
            // on-disk .bin files for the same victims (the dao query
            // alone wouldn't touch the filesystem). Two-step is fine —
            // the sweeper's orphan pass mops up any half-failure.
            val victims = dao.versionsForFile(fileId).filter { it != currentVersionId }
            if (victims.isEmpty()) return
            dao.deleteOtherVersions(fileId, currentVersionId)
            victims.forEach { cacheStore.delete(fileId, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(
                tag = TAG,
                message = "onItemVersionAdvanced failed for $fileId @ $currentVersionId",
                throwable = e,
            )
        }
    }

    private companion object {
        const val TAG = "EditEnvelopeAligner"
    }
}
