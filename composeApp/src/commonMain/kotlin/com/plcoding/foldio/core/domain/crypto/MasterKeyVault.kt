package com.plcoding.foldio.core.domain.crypto

import kotlin.concurrent.Volatile

/**
 * Process-lifetime in-memory holder for the current user's [MasterKey].
 *
 * Lifecycle:
 *  - Login or biometric unlock calls [set]
 *  - All content-encryption call sites read via [get]
 *  - Logout / SESSION_REVOKED / AUTH_TOKEN_REUSE / AUTH_INACTIVITY_EXPIRED call [clear]
 *
 * The master key is never written to disk in plaintext (UPG-001-022). The biometric
 * path persists a hardware-wrapped copy via [MasterKeyStore], which is a separate
 * concern: the vault holds the raw bytes only while the process is alive.
 *
 * Implementations are expected to be thread-safe — concurrent reads from multiple
 * coroutines after login is normal, and the clear-after-logout race must not surface
 * a stale key.
 */
interface MasterKeyVault {

    fun set(masterKey: MasterKey)

    fun get(): MasterKey?

    fun clear()
}

/**
 * Default [MasterKeyVault] backed by a `@Volatile` reference. Reference reads/writes
 * are atomic on every supported platform, and the volatile annotation forbids the
 * compiler from caching stale reads after a clear() on another thread. We don't need
 * read-modify-write semantics — set/get/clear are each a single replacement.
 */
internal class InMemoryMasterKeyVault : MasterKeyVault {

    @Volatile
    private var ref: MasterKey? = null

    override fun set(masterKey: MasterKey) {
        ref = masterKey
    }

    override fun get(): MasterKey? = ref

    override fun clear() {
        ref = null
    }
}
