package com.plcoding.foldio.filemanagement.domain

/**
 * Resolves a human-readable ancestor breadcrumb for an item, used by
 * `FoldioSearchListItem` as the subtitle (e.g. `"Documents > Reports"`) per
 * AC-W6-016. The resolver walks parents from the given item upward via the
 * local Room cache — it does NOT trigger a network fetch.
 *
 * Implementations should:
 *   - return [ROOT_LABEL] for an item whose parent chain is empty
 *     (`parentId == null`, i.e. it lives at root),
 *   - join folder names with [SEPARATOR],
 *   - terminate gracefully when an ancestor isn't in the cache (return
 *     whatever prefix is known) so a partially-synced cache doesn't surface
 *     blank subtitles.
 *
 * Resolution is best-effort and bounded by an in-memory LRU cache; entries
 * are evicted FIFO past [DEFAULT_CACHE_SIZE]. The cache is per-resolver and
 * cleared whenever the underlying item store changes meaningfully (callers
 * may choose to invoke [invalidate] from SSE invalidation paths).
 */
interface ItemPathResolver {

    /**
     * Returns the breadcrumb for the parent chain of [itemId], NOT including
     * the item itself. For a root-level item this returns [ROOT_LABEL].
     */
    suspend fun resolve(itemId: String): String

    /**
     * Drops every cached entry. Suspend so implementations can serialize
     * with in-flight resolution without leaning on JVM-only `synchronized`.
     */
    suspend fun invalidate()

    companion object {
        const val SEPARATOR: String = " > "
        const val ROOT_LABEL: String = "Root"

        /** Soft cap for the in-memory LRU. Tune if profiling reveals churn. */
        const val DEFAULT_CACHE_SIZE: Int = 128
    }
}
