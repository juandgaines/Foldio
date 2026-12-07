package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * ADR-038: [IosMasterKeyStore.purgeLegacySlots] deletes the raw master-key copies older
 * builds left in the Keychain (which survives uninstall). Runs against
 * [InMemoryKeychainAccess]: a bare simulator test binary can't write the real Keychain.
 */
class MasterKeyStoreLegacyPurgeTest {

    private val dispatchers = object : DispatcherProvider {
        override val main = Dispatchers.Default
        override val io = Dispatchers.Default
        override val default = Dispatchers.Default
    }

    private val logger = object : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private val keychain = InMemoryKeychainAccess()
    private val store = IosMasterKeyStore(dispatchers, logger, keychain)

    @Test
    fun `purge deletes the device-credential and worker items but keeps the biometric one`() = runTest {
        keychain.put(LEGACY_DEVICE_ACCOUNT, ByteArray(MasterKey.BYTES) { 1 })
        keychain.put(LEGACY_WORKER_ACCOUNT, ByteArray(MasterKey.BYTES) { 2 })
        keychain.put(BIOMETRIC_ACCOUNT, ByteArray(MasterKey.BYTES) { 3 })

        store.purgeLegacySlots()

        assertNull(keychain.read(LEGACY_DEVICE_ACCOUNT))
        assertNull(keychain.read(LEGACY_WORKER_ACCOUNT))
        assertNotNull(keychain.read(BIOMETRIC_ACCOUNT))
    }

    @Test
    fun `purge is a no-op when no legacy item exists`() = runTest {
        store.purgeLegacySlots()
        store.purgeLegacySlots()

        assertNull(keychain.read(LEGACY_DEVICE_ACCOUNT))
        assertNull(keychain.read(LEGACY_WORKER_ACCOUNT))
    }

    @Test
    fun `a failing delete does not stop the other legacy item from being purged`() = runTest {
        val failing = FailingKeychainAccess(failAccount = LEGACY_DEVICE_ACCOUNT)
        failing.put(LEGACY_WORKER_ACCOUNT, ByteArray(MasterKey.BYTES) { 2 })

        IosMasterKeyStore(dispatchers, logger, failing).purgeLegacySlots()

        assertNull(failing.read(LEGACY_WORKER_ACCOUNT))
    }

    private class FailingKeychainAccess(
        private val failAccount: String,
        private val delegate: InMemoryKeychainAccess = InMemoryKeychainAccess(),
    ) : KeychainAccess by delegate {
        override suspend fun remove(account: String) {
            if (account == failAccount) throw IllegalStateException("SecItemDelete failed")
            delegate.remove(account)
        }
    }

    private companion object {
        const val LEGACY_DEVICE_ACCOUNT = "session.masterKey.device"
        const val LEGACY_WORKER_ACCOUNT = "worker.masterKey"
        const val BIOMETRIC_ACCOUNT = "session.masterKey"
    }
}
