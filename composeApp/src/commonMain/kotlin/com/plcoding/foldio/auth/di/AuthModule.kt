package com.plcoding.foldio.auth.di

import com.plcoding.foldio.MainViewModel
import com.plcoding.foldio.auth.data.AuthApiService
import com.plcoding.foldio.auth.data.AuthRepositoryImpl
import com.plcoding.foldio.auth.data.DataStoreKdfParamsCache
import com.plcoding.foldio.auth.data.KdfParamsCache
import com.plcoding.foldio.auth.data.AutoLockController
import com.plcoding.foldio.auth.data.SessionManagerImpl
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal
import com.plcoding.foldio.auth.domain.ChooserActivityCoordinator
import com.plcoding.foldio.auth.domain.EmailVerificationSignal
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.auth.presentation.biometric.BiometricUnlockViewModel
import com.plcoding.foldio.auth.presentation.emailverify.EmailVerifyViewModel
import com.plcoding.foldio.auth.presentation.login.LoginViewModel
import com.plcoding.foldio.auth.presentation.notifications.NotificationsRationaleViewModel
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingViewModel
import com.plcoding.foldio.auth.presentation.passwordchange.PasswordChangeViewModel
import com.plcoding.foldio.auth.presentation.passwordchangeconfirm.PasswordChangeConfirmViewModel
import com.plcoding.foldio.auth.presentation.register.RegisterViewModel
import com.plcoding.foldio.notifications.DataStoreNotificationsRationalePreferences
import com.plcoding.foldio.notifications.NotificationsRationalePreferences
import com.plcoding.foldio.core.data.crypto.LocalDekSessionCleanup
import com.plcoding.foldio.core.domain.crypto.InMemoryMasterKeyVault
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.crypto.PasswordKdf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Koin qualifier for an application-lifetime [CoroutineScope] used to launch work that
 * MUST outlive the caller's coroutine scope — e.g. logout, which otherwise gets
 * cancelled mid-flight when navigation tears down the ViewModel's scope.
 */
val ApplicationScopeQualifier = named("ApplicationScope")

/**
 * Koin module for the authentication feature (Steps 1.1 + 1.2 + 1.3).
 *
 * SecureTokenStorage is registered in the platform modules because its constructor
 * signature differs between Android (DataStore + CryptoProvider) and iOS (dispatchers
 * only) — see `core/di/PlatformModule.android.kt` and `PlatformModule.ios.kt`.
 */
val authModule = module {
    // Application-lifetime scope for fire-and-forget-style work that must not be
    // cancelled by caller scope teardown (logout). SupervisorJob so a failure in one
    // launched job doesn't cancel siblings.
    single<CoroutineScope>(qualifier = ApplicationScopeQualifier) {
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    // Data layer
    singleOf(::SessionManagerImpl) bind SessionManager::class
    singleOf(::AuthApiService)

    // EXT-004 — KDF params cache. Backed by the same DataStore the rest of the
    // app uses for non-sensitive preferences (registered in the platform
    // modules). Holding the per-account Argon2id params + salt in plain
    // OS-encrypted storage skips the `/auth/params` round-trip on every login
    // and removes one in-memory copy of the salt from the heap (EXT-004 from
    // the Phase 6c external review).
    singleOf(::DataStoreKdfParamsCache) bind KdfParamsCache::class

    // PasswordKdf is `expect class PasswordKdf(dispatchers: DispatcherProvider)` —
    // expect/actual resolves to the platform `actual` implementation transparently
    // at runtime. Single-bound here to avoid duplicate platform bindings. The
    // DispatcherProvider injection (EXT-001/007/009) replaces every prior raw
    // `Dispatchers.Default` reference in the actuals so tests can swap to a
    // TestDispatcherProvider without monkey-patching.
    single { PasswordKdf(get()) }

    // Process-lifetime in-memory holder for the unwrapped master key.
    // [InMemoryMasterKeyVault] is internal; bind via the public [MasterKeyVault]
    // interface so dependents (AuthRepositoryImpl, content-encryption call sites)
    // depend on the abstraction.
    single<MasterKeyVault> { InMemoryMasterKeyVault() }

    // Issue #260: process-lifetime flag raised while an app-initiated OS
    // chooser/picker is open (upload picker, SAF save-as). Consulted by
    // AutoLockController so returning from the app's own chooser doesn't
    // re-lock the vault and drop the in-flight pick/upload. Shared singleton —
    // the picker launch site raises it, the result handler lowers it.
    singleOf(::ChooserActivityCoordinator)

    // Auto-lock consumer (#201). Eagerly created so it starts observing the
    // shared AppLifecycleObserver immediately; re-locks the vault after the
    // configured background window, and the root session gate handles the
    // re-prompt.
    single(createdAtStart = true) {
        AutoLockController(
            appLifecycleObserver = get(),
            settingsPreferences = get(),
            masterKeyVault = get(),
            timeProvider = get(),
            chooserActivityCoordinator = get(),
            scope = get(qualifier = ApplicationScopeQualifier),
        )
    }

    // MasterKeyStore is bound by each platform module (PlatformModule.android.kt /
    // PlatformModule.ios.kt) because the actual class has a different constructor
    // signature on each platform.

    single<AuthRepository> {
        AuthRepositoryImpl(
            authApiService = get(),
            sessionManager = get(),
            passwordKdf = get(),
            masterKeyVault = get(),
            masterKeyStore = get(),
            kdfParamsCache = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            httpClient = get(),
            sessionCleanupParticipants = getAll(),
            localDekCleanup = get<LocalDekSessionCleanup>(),
            logger = get(),
        )
    }

    // AuthDeepLinkRouter is bound by each platform module so the iOS Swift bridge
    // can hold the same instance — see PlatformModule.{android,ios}.kt.

    // UPG-001: process-wide bus for session-lifecycle events (TokenReuse,
    // InactivityExpired, etc.) emitted by the token interceptor; consumed by App.kt.
    single { SessionEventBus() }

    // FIX-LOOP-4 #28: process-wide signal for the post-login biometric
    // enrolment prompt. Owned at the root so the dialog overlays whatever
    // screen the user lands on — fixes the race where the prompt's old
    // owner (LoginViewModel) was already destroyed by the time the prompt
    // tried to show.
    singleOf(::BiometricEnrolmentSignal)

    // Process-wide signal for the email-verification banner on Login. The
    // dedicated verify screen was removed; the deep-link handler (App.kt) and
    // RegisterViewModel write outcomes here and LoginViewModel renders them.
    singleOf(::EmailVerificationSignal)

    // Presentation layer
    viewModelOf(::MainViewModel)
    viewModelOf(::LoginViewModel)
    viewModelOf(::RegisterViewModel)
    viewModelOf(::OnboardingViewModel)
    viewModelOf(::PasswordChangeViewModel)
    viewModelOf(::BiometricUnlockViewModel)

    // FIX-LOOP-5: notifications rationale screen + its preference store.
    singleOf(::DataStoreNotificationsRationalePreferences) bind NotificationsRationalePreferences::class
    viewModelOf(::NotificationsRationaleViewModel)
    // EmailVerifyViewModel + PasswordChangeConfirmViewModel take primitive route
    // arguments (email/token), passed via Koin parametersOf at the composable
    // layer so the ViewModel never depends on navigation Route classes.
    viewModel { params ->
        EmailVerifyViewModel(
            email = params.values.getOrNull(0) as? String,
            authRepository = get(),
        )
    }
    viewModel { params ->
        PasswordChangeConfirmViewModel(
            token = params.values.getOrNull(0) as? String,
            authRepository = get(),
        )
    }
}
