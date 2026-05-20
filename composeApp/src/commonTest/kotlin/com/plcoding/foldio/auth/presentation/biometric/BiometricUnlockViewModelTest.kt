package com.plcoding.foldio.auth.presentation.biometric

import com.plcoding.foldio.auth.test.FakeAuthRepository
import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.auth.test.FakeMasterKeyVault
import com.plcoding.foldio.auth.test.FakeSessionManager
import com.plcoding.foldio.core.domain.crypto.BiometricUnwrapException
import com.plcoding.foldio.core.domain.crypto.BiometricUnwrapFailure
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * UPG-001-029 / -030 / -031 + FIX-LOOP-5 — re-lock screen tests.
 *
 * Two unlock paths now (Figma `Re-lock — Phone` 1949:13004):
 *  - Password — `OnUnlockClick` → `AuthRepository.unlockWithPassword`.
 *  - Biometric — `OnUseBiometricClick` → `MasterKeyStore.unwrap`.
 *
 * The screen does NOT auto-trigger the prompt on enter; biometric only fires
 * on the explicit secondary CTA click and only when [hasBiometric] is true.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BiometricUnlockViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun masterKey(): MasterKey = MasterKey(ByteArray(MasterKey.BYTES) { 1 })

    private fun viewModel(
        repository: FakeAuthRepository = FakeAuthRepository(),
        sessionManager: FakeSessionManager = FakeSessionManager(),
        store: FakeMasterKeyStore = FakeMasterKeyStore(),
        vault: FakeMasterKeyVault = FakeMasterKeyVault(),
    ) = BiometricUnlockViewModel(
        authRepository = repository,
        sessionManager = sessionManager,
        masterKeyStore = store,
        masterKeyVault = vault,
    )

    // --- Password unlock (FIX-LOOP-5) ---------------------------------------

    @Test
    fun `OnUnlockClick calls authRepository unlockWithPassword`() = runTest {
        val repo = FakeAuthRepository()
        val vm = viewModel(repository = repo)

        vm.onAction(BiometricUnlockAction.OnPasswordChange("hunter2"))
        vm.onAction(BiometricUnlockAction.OnUnlockClick)
        runCurrent()

        assertEquals(1, repo.unlockCallCount)
        assertEquals("hunter2", repo.lastUnlockPassword)
        assertEquals(BiometricUnlockState.Stage.Unlocked, vm.state.value.stage)
    }

    @Test
    fun `OnUnlockClick with blank password is a no-op`() = runTest {
        val repo = FakeAuthRepository()
        val vm = viewModel(repository = repo)

        vm.onAction(BiometricUnlockAction.OnUnlockClick)
        runCurrent()

        assertEquals(0, repo.unlockCallCount)
    }

    @Test
    fun `failed password unlock surfaces an error banner and stays Cancelled`() = runTest {
        val repo = FakeAuthRepository().apply {
            nextUnlockResult = Result.Failure(
                com.plcoding.foldio.auth.domain.AuthError.InvalidCredentials,
            )
        }
        val vm = viewModel(repository = repo)

        vm.onAction(BiometricUnlockAction.OnPasswordChange("wrong-password"))
        vm.onAction(BiometricUnlockAction.OnUnlockClick)
        runCurrent()

        assertEquals(BiometricUnlockState.Stage.Cancelled, vm.state.value.stage)
        assertNotNull(vm.state.value.errorBanner)
    }

    // --- Biometric unlock ----------------------------------------------------

    @Test
    fun `OnUseBiometricClick calls masterKeyStore unwrap and populates vault`() = runTest {
        val key = masterKey()
        val store = FakeMasterKeyStore(enrolled = key, enrolledKindValue = EnrolmentKind.BIOMETRIC)
        val vault = FakeMasterKeyVault()
        val vm = viewModel(store = store, vault = vault)
        val emitted = mutableListOf<BiometricUnlockEvent>()
        val job = launch { vm.events.toList(emitted) }

        vm.onAction(BiometricUnlockAction.OnUseBiometricClick)
        runCurrent()

        assertEquals(1, store.unwrapCallCount)
        assertEquals(key, vault.get())
        // R5.2b: Worker slot refreshed with the same key handed to the vault.
        assertEquals(1, store.enrollWorkerKeyCallCount)
        assertEquals(key, store.lastEnrolledWorkerKey)
        assertEquals(BiometricUnlockState.Stage.Unlocked, vm.state.value.stage)
        assertTrue(emitted.any { it is BiometricUnlockEvent.Unlocked })

        job.cancel()
    }

    // R5.2b RF-002: Worker-slot refresh is best-effort. A hardware transient on
    // enrollWorkerKey must NOT roll back the foreground unlock — the vault was
    // already populated and the user expects to land on Home.
    @Test
    fun `enrollWorkerKey hardware failure does not fail the foreground unlock`() = runTest {
        val key = masterKey()
        val store = EnrollWorkerKeyThrowingStore(unwrapped = key)
        val vault = FakeMasterKeyVault()
        val vm = BiometricUnlockViewModel(
            authRepository = FakeAuthRepository(),
            sessionManager = FakeSessionManager(),
            masterKeyStore = store,
            masterKeyVault = vault,
        )
        val emitted = mutableListOf<BiometricUnlockEvent>()
        val job = launch { vm.events.toList(emitted) }

        vm.onAction(BiometricUnlockAction.OnUseBiometricClick)
        runCurrent()

        assertEquals(key, vault.get())
        assertEquals(BiometricUnlockState.Stage.Unlocked, vm.state.value.stage)
        assertEquals(null, vm.state.value.errorBanner)
        assertTrue(emitted.any { it is BiometricUnlockEvent.Unlocked })

        job.cancel()
    }

    @Test
    fun `USER_CANCELLED biometric leaves vault untouched and surfaces banner`() = runTest {
        val store = ScriptedMasterKeyStore(failure = BiometricUnwrapFailure.USER_CANCELLED)
        val vault = FakeMasterKeyVault()
        val vm = BiometricUnlockViewModel(
            authRepository = FakeAuthRepository(),
            sessionManager = FakeSessionManager(),
            masterKeyStore = store,
            masterKeyVault = vault,
        )

        vm.onAction(BiometricUnlockAction.OnUseBiometricClick)
        runCurrent()

        assertEquals(0, vault.setCallCount)
        assertEquals(BiometricUnlockState.Stage.Cancelled, vm.state.value.stage)
        assertNotNull(vm.state.value.errorBanner)
    }

    @Test
    fun `LOCKOUT lands in Cancelled stage with a banner`() = runTest {
        val store = ScriptedMasterKeyStore(failure = BiometricUnwrapFailure.LOCKOUT)
        val vault = FakeMasterKeyVault()
        val vm = BiometricUnlockViewModel(
            authRepository = FakeAuthRepository(),
            sessionManager = FakeSessionManager(),
            masterKeyStore = store,
            masterKeyVault = vault,
        )

        vm.onAction(BiometricUnlockAction.OnUseBiometricClick)
        runCurrent()

        assertEquals(BiometricUnlockState.Stage.Cancelled, vm.state.value.stage)
        assertNotNull(vm.state.value.errorBanner)
    }

    @Test
    fun `KEY_INVALIDATED lands in Cancelled stage so user can fall back to passphrase`() =
        runTest {
            val store = ScriptedMasterKeyStore(failure = BiometricUnwrapFailure.KEY_INVALIDATED)
            val vault = FakeMasterKeyVault()
            val vm = BiometricUnlockViewModel(
                authRepository = FakeAuthRepository(),
                sessionManager = FakeSessionManager(),
                masterKeyStore = store,
                masterKeyVault = vault,
            )

            vm.onAction(BiometricUnlockAction.OnUseBiometricClick)
            runCurrent()

            assertEquals(BiometricUnlockState.Stage.Cancelled, vm.state.value.stage)
            assertNotNull(vm.state.value.errorBanner)
        }

    // --- Sign in to a different account --------------------------------------

    @Test
    fun `OnSignInDifferentAccountClick clears local state and emits NavigateToLogin`() = runTest {
        val store = FakeMasterKeyStore(enrolled = masterKey())
        val vault = FakeMasterKeyVault(initial = masterKey())
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-token",
            initialIsHydrated = true,
        )
        val vm = viewModel(
            sessionManager = sessionManager,
            store = store,
            vault = vault,
        )
        val emitted = mutableListOf<BiometricUnlockEvent>()
        val job = launch { vm.events.toList(emitted) }

        vm.onAction(BiometricUnlockAction.OnSignInDifferentAccountClick)
        runCurrent()

        assertEquals(1, vault.clearCallCount)
        assertEquals(1, store.clearCallCount)
        // R5.2b RF-001: account switch is logout — Worker slot wiped alongside.
        assertEquals(1, store.clearWorkerKeyCallCount)
        assertTrue(emitted.any { it is BiometricUnlockEvent.NavigateToLogin })

        job.cancel()
    }

    // --- Initial state -------------------------------------------------------

    @Test
    fun `initial state is Idle with no banner and no auto-trigger`() {
        val store = FakeMasterKeyStore(enrolled = masterKey())
        val vm = viewModel(store = store)

        val state = vm.state.value
        assertEquals(BiometricUnlockState.Stage.Idle, state.stage)
        assertEquals(null, state.errorBanner)
        assertEquals(0, store.unwrapCallCount)
    }
}

/**
 * One-off [MasterKeyStore] that throws a configurable [BiometricUnwrapException]
 * on every `unwrap()` so each failure mode in [BiometricUnwrapFailure] can be
 * exercised individually.
 */
private class ScriptedMasterKeyStore(
    private val failure: BiometricUnwrapFailure,
) : MasterKeyStore {

    override suspend fun isBiometricAvailable(): Boolean = true
    override suspend fun enrolledKind(): EnrolmentKind = EnrolmentKind.BIOMETRIC
    override suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind) = Unit
    override suspend fun unwrap(): MasterKey = throw BiometricUnwrapException(failure)
    override suspend fun clear() = Unit
    override suspend fun enrollWorkerKey(masterKey: MasterKey) = Unit
    override suspend fun unwrapWorkerKey(): MasterKey? = null
    override suspend fun clearWorkerKey() = Unit
}

/**
 * [MasterKeyStore] whose `unwrap()` succeeds with [unwrapped] but `enrollWorkerKey`
 * throws an `IllegalStateException` — used to assert RF-002: the foreground unlock
 * must not roll back on a Worker-slot hardware transient.
 */
private class EnrollWorkerKeyThrowingStore(
    private val unwrapped: MasterKey,
) : MasterKeyStore {

    override suspend fun isBiometricAvailable(): Boolean = true
    override suspend fun enrolledKind(): EnrolmentKind = EnrolmentKind.BIOMETRIC
    override suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind) = Unit
    override suspend fun unwrap(): MasterKey = unwrapped
    override suspend fun clear() = Unit
    override suspend fun enrollWorkerKey(masterKey: MasterKey): Unit =
        throw IllegalStateException("simulated Keystore transient")
    override suspend fun unwrapWorkerKey(): MasterKey? = null
    override suspend fun clearWorkerKey() = Unit
}
