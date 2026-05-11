package com.plcoding.foldio.auth.data

import com.plcoding.foldio.core.domain.crypto.KdfParams

/**
 * In-memory [KdfParamsCache] for tests. Tracks call counts so tests can assert
 * the cache is read on login, written on register, and cleared on
 * confirmPasswordChange / logout. Internal package because we share visibility
 * with `AuthRepositoryImpl`'s tests.
 */
internal class InMemoryKdfParamsCache : KdfParamsCache {
    private val store = mutableMapOf<String, KdfParams>()

    var getCallCount: Int = 0
        private set
    var putCallCount: Int = 0
        private set
    var removeCallCount: Int = 0
        private set
    var lastRemovedEmail: String? = null
        private set
    var lastPutEmail: String? = null
        private set

    override suspend fun get(email: String): KdfParams? {
        getCallCount++
        return store[email]
    }

    override suspend fun put(email: String, params: KdfParams) {
        putCallCount++
        lastPutEmail = email
        store[email] = params
    }

    override suspend fun remove(email: String) {
        removeCallCount++
        lastRemovedEmail = email
        store.remove(email)
    }

    override suspend fun clearAll() {
        store.clear()
    }

    fun snapshot(): Map<String, KdfParams> = store.toMap()
}
