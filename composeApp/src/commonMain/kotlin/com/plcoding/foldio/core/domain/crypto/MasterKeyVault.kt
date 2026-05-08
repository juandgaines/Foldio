package com.plcoding.foldio.core.domain.crypto

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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

    /**
     * Observable view of "is the master key currently in memory?". Used by the root
     * session gate ([com.plcoding.foldio.MainViewModel]) to decide on cold start
     * whether the user can proceed to content (vault populated by login or
     * biometric unwrap) or must first unlock (tokens hydrated, vault empty).
     *
     * Emits `false` after every [clear] and `true` after every [set]. Initial value
     * is `false` since the vault always starts empty on cold process start.
     */
    val isUnlocked: StateFlow<Boolean>

    fun set(masterKey: MasterKey)

    fun get(): MasterKey?

    fun clear()
}

/**
 * Default [MasterKeyVault] backed by a [MutableStateFlow]. Reference reads/writes are
 * atomic (StateFlow.value reads are lock-free) and changes propagate to observers
 * via the standard StateFlow contract. We don't need read-modify-write semantics —
 * set/get/clear are each a single replacement.
 */
internal class InMemoryMasterKeyVault : MasterKeyVault {

    private val ref = MutableStateFlow<MasterKey?>(null)

    private val _isUnlocked = MutableStateFlow(false)
    override val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    override fun set(masterKey: MasterKey) {
        ref.value = masterKey
        _isUnlocked.value = true
    }

    override fun get(): MasterKey? = ref.value

    override fun clear() {
        ref.value = null
        _isUnlocked.value = false
    }
}
