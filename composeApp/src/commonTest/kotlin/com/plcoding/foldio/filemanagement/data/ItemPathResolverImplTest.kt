package com.plcoding.foldio.filemanagement.data

import androidx.paging.PagingSource
import com.plcoding.foldio.core.database.ItemDao
import com.plcoding.foldio.core.database.ItemEntity
import com.plcoding.foldio.filemanagement.domain.ItemPathResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins AC-W6-016: the search row subtitle is the parent-folder breadcrumb.
 * The resolver walks ancestors via [ItemDao.getById] and memoizes results.
 */
class ItemPathResolverImplTest {

    @Test
    fun `root-level item resolves to Root`() = runTest {
        val dao = FakeItemDao(
            entities = mapOf(
                "file-1" to entity(id = "file-1", parentId = null, name = "a.pdf"),
            ),
        )
        val resolver = ItemPathResolverImpl(dao)

        val path = resolver.resolve("file-1")

        assertEquals(ItemPathResolver.ROOT_LABEL, path)
    }

    @Test
    fun `single-level nested item resolves to parent name`() = runTest {
        val dao = FakeItemDao(
            entities = mapOf(
                "folder-a" to entity(id = "folder-a", parentId = null, name = "Documents"),
                "file-1" to entity(id = "file-1", parentId = "folder-a", name = "report.pdf"),
            ),
        )
        val resolver = ItemPathResolverImpl(dao)

        val path = resolver.resolve("file-1")

        assertEquals("Documents", path)
    }

    @Test
    fun `deep nesting resolves to ancestor chain joined root-first`() = runTest {
        val dao = FakeItemDao(
            entities = mapOf(
                "folder-a" to entity(id = "folder-a", parentId = null, name = "Documents"),
                "folder-b" to entity(id = "folder-b", parentId = "folder-a", name = "Reports"),
                "folder-c" to entity(id = "folder-c", parentId = "folder-b", name = "2026"),
                "file-1" to entity(id = "file-1", parentId = "folder-c", name = "q1.pdf"),
            ),
        )
        val resolver = ItemPathResolverImpl(dao)

        val path = resolver.resolve("file-1")

        assertEquals("Documents > Reports > 2026", path)
    }

    @Test
    fun `unknown item id resolves to Root - defensive default`() = runTest {
        val dao = FakeItemDao(entities = emptyMap())
        val resolver = ItemPathResolverImpl(dao)

        val path = resolver.resolve("missing")

        assertEquals(ItemPathResolver.ROOT_LABEL, path)
    }

    @Test
    fun `missing ancestor in the middle returns the prefix that was resolvable`() = runTest {
        // folder-b's parent is "folder-a" but that row isn't cached. The resolver
        // returns whatever it could walk so the UI doesn't display a blank.
        val dao = FakeItemDao(
            entities = mapOf(
                "folder-b" to entity(id = "folder-b", parentId = "folder-a", name = "Reports"),
                "file-1" to entity(id = "file-1", parentId = "folder-b", name = "q1.pdf"),
            ),
        )
        val resolver = ItemPathResolverImpl(dao)

        val path = resolver.resolve("file-1")

        assertEquals("Reports", path)
    }

    @Test
    fun `cache hit on second resolve does not re-query the DAO`() = runTest {
        val dao = FakeItemDao(
            entities = mapOf(
                "folder-a" to entity(id = "folder-a", parentId = null, name = "Documents"),
                "file-1" to entity(id = "file-1", parentId = "folder-a", name = "report.pdf"),
            ),
        )
        val resolver = ItemPathResolverImpl(dao)

        resolver.resolve("file-1")
        val callsAfterFirst = dao.getByIdCalls.size

        resolver.resolve("file-1")
        val callsAfterSecond = dao.getByIdCalls.size

        assertEquals(
            callsAfterFirst,
            callsAfterSecond,
            "second resolve must be served from the LRU; calls=${dao.getByIdCalls}",
        )
    }

    @Test
    fun `invalidate clears the cache so next resolve re-queries the DAO`() = runTest {
        val dao = FakeItemDao(
            entities = mapOf(
                "folder-a" to entity(id = "folder-a", parentId = null, name = "Documents"),
                "file-1" to entity(id = "file-1", parentId = "folder-a", name = "report.pdf"),
            ),
        )
        val resolver = ItemPathResolverImpl(dao)

        resolver.resolve("file-1")
        val callsAfterFirst = dao.getByIdCalls.size
        resolver.invalidate()
        resolver.resolve("file-1")

        assertEquals(
            callsAfterFirst * 2,
            dao.getByIdCalls.size,
            "invalidate must force a re-walk; calls=${dao.getByIdCalls}",
        )
    }

    @Test
    fun `cyclic parent chain terminates and does not infinite-loop`() = runTest {
        // a -> b -> a (intentionally broken). The resolver should terminate
        // and surface the names it walked once.
        val dao = FakeItemDao(
            entities = mapOf(
                "a" to entity(id = "a", parentId = "b", name = "A"),
                "b" to entity(id = "b", parentId = "a", name = "B"),
                "file-1" to entity(id = "file-1", parentId = "a", name = "f.pdf"),
            ),
        )
        val resolver = ItemPathResolverImpl(dao)

        val path = resolver.resolve("file-1")

        assertEquals("B > A", path)
    }

    @Test
    fun `100 concurrent resolves for same itemId invoke DAO exactly once per id - pins TOCTOU fix`() = runTest {
        // Pins WARN-001: a previous double-mutex-lock pattern allowed N concurrent
        // callers for the same itemId to all miss the cache, all walk Room, then
        // all write the same value. After consolidating into a single withLock
        // scope covering check + walk + write, the second-through-Nth callers
        // must read the cache and skip the DAO walk entirely.
        val dao = FakeItemDao(
            entities = mapOf(
                "folder-a" to entity(id = "folder-a", parentId = null, name = "Documents"),
                "file-1" to entity(id = "file-1", parentId = "folder-a", name = "report.pdf"),
            ),
        )
        val resolver = ItemPathResolverImpl(dao)

        // Force real parallel execution off the test scheduler so concurrent
        // calls can actually race the mutex. runTest's default dispatcher is
        // single-threaded and would serialize without revealing the gap.
        val paths = withContext(Dispatchers.Default) {
            (1..100)
                .map { async { resolver.resolve("file-1") } }
                .awaitAll()
        }

        assertEquals(100, paths.size)
        paths.forEach { assertEquals("Documents", it) }

        // Exactly 2 DAO calls expected from the first resolve: getById("file-1")
        // + getById("folder-a"). All 99 subsequent resolves must hit the cache.
        assertEquals(
            listOf("file-1", "folder-a"),
            dao.getByIdCalls.toList(),
            "DAO must be walked exactly once across 100 concurrent resolves; calls=${dao.getByIdCalls}",
        )
    }

    @Test
    fun `LRU evicts beyond cacheSize`() = runTest {
        val dao = FakeItemDao(
            entities = mapOf(
                "folder-a" to entity(id = "folder-a", parentId = null, name = "A"),
                "f1" to entity(id = "f1", parentId = "folder-a", name = "1"),
                "f2" to entity(id = "f2", parentId = "folder-a", name = "2"),
                "f3" to entity(id = "f3", parentId = "folder-a", name = "3"),
            ),
        )
        val resolver = ItemPathResolverImpl.forTesting(dao, cacheSize = 2)

        resolver.resolve("f1")
        resolver.resolve("f2")
        resolver.resolve("f3") // should evict f1
        val callsBefore = dao.getByIdCalls.size

        resolver.resolve("f1") // re-walk f1 because it was evicted
        val callsAfter = dao.getByIdCalls.size

        // f1 walk visits its own row + its parent — at least one more getById
        // call than the cache-only case.
        assertEquals(true, callsAfter > callsBefore, "f1 must be re-resolved after eviction")
    }

    private fun entity(
        id: String,
        parentId: String?,
        name: String,
    ): ItemEntity = ItemEntity(
        id = id,
        name = name,
        type = if (id.startsWith("folder")) "FOLDER" else "REGULAR",
        parentId = parentId,
        mimeType = null,
        sizeBytes = null,
        currentVersionId = null,
        createdAt = 0,
        updatedAt = 0,
    )
}

// region FakeItemDao -------------------------------------------------------------

private class FakeItemDao(
    private val entities: Map<String, ItemEntity>,
) : ItemDao {

    val getByIdCalls = mutableListOf<String>()

    override suspend fun getById(id: String): ItemEntity? {
        getByIdCalls += id
        return entities[id]
    }

    // The rest are unused by ItemPathResolver — safe defaults.

    override fun pagingSourceByNameAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity> =
        unsupported()
    override fun pagingSourceByNameDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity> =
        unsupported()
    override fun pagingSourceByDateAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity> =
        unsupported()
    override fun pagingSourceByDateDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity> =
        unsupported()
    override fun pagingSourceBySizeAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity> =
        unsupported()
    override fun pagingSourceBySizeDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity> =
        unsupported()
    override fun pagingSourceByTypeAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity> =
        unsupported()
    override fun pagingSourceByTypeDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?): PagingSource<Int, ItemEntity> =
        unsupported()

    override suspend fun getByParentId(parentId: String?): List<ItemEntity> = emptyList()
    override fun observeFoldersByParentId(parentId: String?): Flow<List<ItemEntity>> = flowOf(emptyList())
    override suspend fun getRecents(limit: Int): List<ItemEntity> = emptyList()
    override suspend fun upsertAll(items: List<ItemEntity>) = Unit
    override suspend fun upsert(item: ItemEntity) = Unit
    override suspend fun deleteById(id: String) = Unit
    override suspend fun updateParentId(id: String, newParentId: String?) = Unit
    override suspend fun clearByParent(parentId: String?) = Unit
    override suspend fun countByParent(parentId: String?): Int = 0
    override suspend fun clearAll() = Unit

    private fun unsupported(): Nothing =
        throw UnsupportedOperationException("Not used by ItemPathResolverImplTest")
}

// endregion
