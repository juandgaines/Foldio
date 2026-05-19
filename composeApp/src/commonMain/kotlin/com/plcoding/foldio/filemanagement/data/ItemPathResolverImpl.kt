package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.filemanagement.data.database.ItemDao
import com.plcoding.foldio.filemanagement.domain.ItemPathResolver
import com.plcoding.foldio.filemanagement.domain.ItemPathResolver.Companion.DEFAULT_CACHE_SIZE
import com.plcoding.foldio.filemanagement.domain.ItemPathResolver.Companion.ROOT_LABEL
import com.plcoding.foldio.filemanagement.domain.ItemPathResolver.Companion.SEPARATOR
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Walks the ancestor chain of an item via [ItemDao.getById]. The result is
 * memoized in a bounded LRU map (FIFO eviction at [DEFAULT_CACHE_SIZE]).
 *
 * Resolution starts at the item's parent (not the item itself, per
 * AC-W6-016) and accumulates folder names walking upward until either:
 *   - `parentId == null` is reached → emit the path so far (or [ROOT_LABEL]
 *     if no ancestors at all), or
 *   - a parent is missing from the cache → return what we have. A
 *     partial breadcrumb is better than a blank one.
 *
 * Path entries are ordered root-first ("A > B > C" means C is the direct
 * parent of the item).
 */
internal class ItemPathResolverImpl(
    private val itemDao: ItemDao,
) : ItemPathResolver {

    /**
     * Test seam — production callers always use [DEFAULT_CACHE_SIZE]. Mutable
     * so `forTesting(...)` can shrink the LRU bound without exposing a
     * second public constructor (which would create a Koin `singleOf`
     * ambiguity).
     */
    private var cacheSize: Int = DEFAULT_CACHE_SIZE

    private val mutex = Mutex()
    private val cache: LinkedHashMap<String, String> = LinkedHashMap()

    override suspend fun resolve(itemId: String): String = mutex.withLock {
        // Single lock scope covers cache-check + Room walk + cache-write so
        // concurrent callers for the same itemId serialize and the second one
        // reads the value populated by the first instead of repeating the walk.
        cache[itemId]?.let { return@withLock it }

        val item = itemDao.getById(itemId) ?: return@withLock ROOT_LABEL
        val ancestors = mutableListOf<String>()
        var nextParentId = item.parentId
        // Guard against unexpectedly deep / cyclic chains; the visited set
        // is cheap insurance — Room rows should never form a cycle, but a
        // bad migration shouldn't lock the resolver.
        val visited = HashSet<String>()

        while (nextParentId != null) {
            if (!visited.add(nextParentId)) break
            val parent = itemDao.getById(nextParentId) ?: break
            ancestors.add(parent.name)
            nextParentId = parent.parentId
        }

        val path = if (ancestors.isEmpty()) {
            ROOT_LABEL
        } else {
            ancestors.asReversed().joinToString(SEPARATOR)
        }

        put(itemId, path)
        path
    }

    override suspend fun invalidate() {
        mutex.withLock { cache.clear() }
    }

    private fun put(key: String, value: String) {
        cache.remove(key)
        cache[key] = value
        while (cache.size > cacheSize) {
            val eldest = cache.entries.iterator().next()
            cache.remove(eldest.key)
        }
    }

    internal companion object {
        /** Visible for testing: create a resolver with a shrunken LRU bound. */
        internal fun forTesting(itemDao: ItemDao, cacheSize: Int): ItemPathResolverImpl =
            ItemPathResolverImpl(itemDao).also { it.cacheSize = cacheSize }
    }
}
