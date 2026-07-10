package com.plcoding.foldio

import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.auth.test.FakeMasterKeyVault
import com.plcoding.foldio.auth.test.FakeOnboardingPreferences
import com.plcoding.foldio.auth.test.FakeSessionManager
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Regression tests for BUG-001 + UPG-001 cold-start unlock. Pin the
 * [MainViewModel] contract so the root session gate can never silently regress
 * to composable-local `remember { mutableStateOf(...) }` state owned by [App].
 *
 * UPG-001 expanded the gate from a 2-output (logged-in / not) to a 3-output
 * (NotLoggedIn / LoggedInLocked / LoggedInUnlocked) state machine — the master
 * key only ever lives in memory (UPG-001-022 / -024) so a cold start with
 * persisted tokens always starts Locked and must unwrap before HomeGraph.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        sessionManager: FakeSessionManager = FakeSessionManager(),
        vault: FakeMasterKeyVault = FakeMasterKeyVault(),
        store: FakeMasterKeyStore = FakeMasterKeyStore(),
        prefs: FakeOnboardingPreferences = FakeOnboardingPreferences(initialValue = true),
    ): MainViewModel = MainViewModel(
        sessionManager = sessionManager,
        masterKeyVault = vault,
        masterKeyStore = store,
        onboardingPreferences = prefs,
        logger = NoOpFoldioLogger,
    )

    private object NoOpFoldioLogger : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    @Test
    fun `initial state is Loading`() = runTest {
        // Session manager reports NOT yet hydrated — the gate cannot decide
        // routing until SessionManagerImpl finishes its encrypted-storage read.
        val sessionManager = FakeSessionManager(initialIsHydrated = false)

        val vm = viewModel(sessionManager = sessionManager)

        // `stateIn(WhileSubscribed)` returns `initialValue` until someone
        // actively collects — and we want that exact behavior here: a freshly-
        // constructed ViewModel, with no subscribers yet, must expose `Loading`
        // via `.value` so the root composable renders the loading indicator on
        // first composition.
        assertEquals(MainUiState.Loading, vm.uiState.value)
    }

    @Test
    fun `not-logged-in surfaces NotLoggedIn with the onboarding flag`() = runTest {
        val vm = viewModel(
            sessionManager = FakeSessionManager(initialIsHydrated = true),
            prefs = FakeOnboardingPreferences(initialValue = false),
        )

        val state = vm.uiState.first { it !is MainUiState.Loading }

        assertIs<MainUiState.NotLoggedIn>(state)
        assertFalse(state.isOnboardingComplete)
    }

    @Test
    fun `logged-in but vault locked with biometric enrolment surfaces LoggedInLocked with biometric true`() =
        runTest {
            val vm = viewModel(
                sessionManager = FakeSessionManager(
                    initialAccessToken = "access-token",
                    initialIsHydrated = true,
                ),
                store = FakeMasterKeyStore(enrolled = MasterKey(ByteArray(MasterKey.BYTES) { 1 })),
            )

            val state = vm.uiState.first { it !is MainUiState.Loading }

            assertIs<MainUiState.LoggedInLocked>(state)
            assertTrue(state.hasBiometricEnrolment)
        }

    @Test
    fun `logged-in but vault locked without biometric enrolment surfaces LoggedInLocked with biometric false`() =
        runTest {
            val vm = viewModel(
                sessionManager = FakeSessionManager(
                    initialAccessToken = "access-token",
                    initialIsHydrated = true,
                ),
                store = FakeMasterKeyStore(), // no enrolment
            )

            val state = vm.uiState.first { it !is MainUiState.Loading }

            assertIs<MainUiState.LoggedInLocked>(state)
            assertFalse(state.hasBiometricEnrolment)
        }

    @Test
    fun `logged-in with vault unlocked surfaces LoggedInUnlocked`() = runTest {
        val vm = viewModel(
            sessionManager = FakeSessionManager(
                initialAccessToken = "access-token",
                initialIsHydrated = true,
            ),
            vault = FakeMasterKeyVault(initial = MasterKey(ByteArray(MasterKey.BYTES) { 1 })),
        )

        val state = vm.uiState.first { it !is MainUiState.Loading }

        assertEquals(MainUiState.LoggedInUnlocked, state)
    }

    @Test
    fun `unlocking the vault transitions LoggedInLocked to LoggedInUnlocked`() = runTest {
        val vault = FakeMasterKeyVault()
        val vm = viewModel(
            sessionManager = FakeSessionManager(
                initialAccessToken = "access-token",
                initialIsHydrated = true,
            ),
            vault = vault,
        )

        // First settle: locked because the vault is empty even though tokens
        // are present.
        val locked = vm.uiState.first { it is MainUiState.LoggedInLocked }
        assertIs<MainUiState.LoggedInLocked>(locked)

        // Simulate biometric unwrap (or fresh-login unwrap) populating the
        // vault — the gate must immediately re-emit LoggedInUnlocked.
        vault.set(MasterKey(ByteArray(MasterKey.BYTES) { 2 }))

        val unlocked = vm.uiState.first { it is MainUiState.LoggedInUnlocked }
        assertEquals(MainUiState.LoggedInUnlocked, unlocked)
    }

    @Test
    fun `device-credential cold start locks the foreground but refreshes the worker slot`() =
        runTest {
            // Issue 3 (lock on cold start): a user with tokens persisted AND a
            // DEVICE_CREDENTIAL enrolment must NO LONGER land directly on Home —
            // the gate resolves to LoggedInLocked and requires an explicit unlock
            // (password; biometric CTA hidden as hasBiometricEnrolment is false).
            // The FOREGROUND vault stays empty. BUT the gate still refreshes the
            // background Worker-key slot (silent unwrap → enrollWorkerKey) so
            // background uploads / external-edit save-back keep working after a
            // kill — regression fix: removing this left the slot "empty" and
            // save-back failed (device-tested).
            val vault = FakeMasterKeyVault()
            val store = FakeMasterKeyStore(
                enrolled = MasterKey(ByteArray(MasterKey.BYTES) { 1 }),
                enrolledKindValue = EnrolmentKind.DEVICE_CREDENTIAL,
            )
            val vm = viewModel(
                sessionManager = FakeSessionManager(
                    initialAccessToken = "access-token",
                    initialIsHydrated = true,
                ),
                vault = vault,
                store = store,
            )

            val state = vm.uiState.first { it is MainUiState.LoggedInLocked }

            assertIs<MainUiState.LoggedInLocked>(state)
            assertEquals(false, state.hasBiometricEnrolment)
            // The lock: foreground vault stays empty → unlock required.
            assertFalse(vault.isUnlocked.value)
            // The fix: unwrap ran ONCE to feed the Worker slot (not the vault).
            assertEquals(1, store.unwrapCallCount)
            assertEquals(1, store.enrollWorkerKeyCallCount)
        }

    @Test
    fun `device-credential blob with no session is cleaned up on cold start`() = runTest {
        // Issue 3 (review NOTE-003) — defensive cleanup: a DEVICE_CREDENTIAL blob
        // left behind with no live session (a logout that failed to clear it, or
        // uninstall+reinstall) must be wiped so it can't offer an unlock for a dead
        // session. Both the foreground blob and the Worker slot are cleared (ADR-011),
        // and the master key is never unwrapped.
        val store = FakeMasterKeyStore(
            enrolled = MasterKey(ByteArray(MasterKey.BYTES) { 1 }),
            enrolledKindValue = EnrolmentKind.DEVICE_CREDENTIAL,
        )
        val vm = viewModel(
            // hydrated but no access token → not logged in.
            sessionManager = FakeSessionManager(initialIsHydrated = true),
            store = store,
        )

        val state = vm.uiState.first { it is MainUiState.NotLoggedIn }

        assertIs<MainUiState.NotLoggedIn>(state)
        assertEquals(1, store.clearCallCount)
        assertEquals(1, store.clearWorkerKeyCallCount)
        assertEquals(0, store.unwrapCallCount)
    }

    @Test
    fun `biometric enrolment surfaces LoggedInLocked without auto-unwrapping`() = runTest {
        // FIX-LOOP-2 #3: a BIOMETRIC enrolment must NOT trigger a silent unwrap
        // — the user-driven biometric prompt happens on BiometricUnlockScreen,
        // not in the gate. The gate just publishes LoggedInLocked.
        val store = FakeMasterKeyStore(
            enrolled = MasterKey(ByteArray(MasterKey.BYTES) { 1 }),
            enrolledKindValue = EnrolmentKind.BIOMETRIC,
        )
        val vm = viewModel(
            sessionManager = FakeSessionManager(
                initialAccessToken = "access-token",
                initialIsHydrated = true,
            ),
            store = store,
        )

        val state = vm.uiState.first { it !is MainUiState.Loading }

        assertIs<MainUiState.LoggedInLocked>(state)
        assertTrue(state.hasBiometricEnrolment)
        assertEquals(0, store.unwrapCallCount)
    }

    @Test
    fun `session loss after unlock returns to NotLoggedIn`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-token",
            initialIsHydrated = true,
        )
        val vault = FakeMasterKeyVault(initial = MasterKey(ByteArray(MasterKey.BYTES) { 1 }))
        val vm = viewModel(sessionManager = sessionManager, vault = vault)

        val unlocked = vm.uiState.first { it is MainUiState.LoggedInUnlocked }
        assertEquals(MainUiState.LoggedInUnlocked, unlocked)

        // SESSION_REVOKED / TokenReuse / explicit logout — sessionManager flips,
        // and SessionManager.clearSession() also clears the vault. We simulate
        // both side-effects.
        sessionManager.setLoggedIn(false)
        vault.clear()

        val notLoggedIn = vm.uiState.first { it is MainUiState.NotLoggedIn }
        assertIs<MainUiState.NotLoggedIn>(notLoggedIn)
        assertTrue(notLoggedIn.isOnboardingComplete)
    }
}
