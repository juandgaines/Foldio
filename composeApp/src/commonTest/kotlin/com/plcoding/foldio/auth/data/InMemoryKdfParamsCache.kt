package com.plcoding.foldio.auth.data

import com.plcoding.foldio.core.domain.crypto.KdfParams

/**
 * In-memory [KdfParamsCache] for tests. Tracks call counts so tests can assert
 * the cache is read on login, written on register, and cleared on
 * confirmPasswordChange / logout. Internal package because we share visibility
 * with `AuthRepositoryImpl`'s tests.
 */
internal class InMemoryKdfParamsCache : KdfParamsCache {
    private val paramsStore = mutableMapOf<String, KdfParams>()
    private val wrappedStore = mutableMapOf<String, ByteArray>()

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
        return paramsStore[email]
    }

    override suspend fun getWrappedMasterKey(email: String): ByteArray? = wrappedStore[email]

    override suspend fun put(
        email: String,
        params: KdfParams,
        wrappedMasterKey: ByteArray,
    ) {
        putCallCount++
        lastPutEmail = email
        paramsStore[email] = params
        wrappedStore[email] = wrappedMasterKey
    }

    override suspend fun remove(email: String) {
        removeCallCount++
        lastRemovedEmail = email
        paramsStore.remove(email)
        wrappedStore.remove(email)
    }

    override suspend fun clearAll() {
        paramsStore.clear()
        wrappedStore.clear()
    }

    fun snapshot(): Map<String, KdfParams> = paramsStore.toMap()
}
