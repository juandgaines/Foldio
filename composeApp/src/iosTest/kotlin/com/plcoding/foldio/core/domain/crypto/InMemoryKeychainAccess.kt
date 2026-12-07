package com.plcoding.foldio.core.domain.crypto

/**
 * In-memory [KeychainAccess] double for unit tests. The real `Security`
 * framework can't be written from a bare Kotlin/Native simulator test binary
 * (no keychain-access-group entitlement → `SecItemAdd` fails
 * `errSecMissingEntitlement`), so this exercises [IosMasterKeyStore]'s
 * biometric-blob and legacy-purge *logic* (account routing, byte-length
 * validation, MasterKey wrapping) without touching the OS. Defensive copies on
 * put/read mirror the real value-semantics so callers can zero their buffers.
 */
internal class InMemoryKeychainAccess : KeychainAccess {
    private val store = mutableMapOf<String, ByteArray>()

    override suspend fun put(account: String, data: ByteArray): Boolean {
        store[account] = data.copyOf()
        return true
    }

    override suspend fun read(account: String): ByteArray? = store[account]?.copyOf()

    override suspend fun remove(account: String) {
        store.remove(account)
    }
}
