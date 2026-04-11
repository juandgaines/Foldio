package com.plcoding.foldio.auth.di

import com.plcoding.foldio.MainViewModel
import com.plcoding.foldio.auth.data.AuthApiService
import com.plcoding.foldio.auth.data.AuthRepositoryImpl
import com.plcoding.foldio.auth.data.SessionManagerImpl
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.auth.presentation.login.LoginViewModel
import com.plcoding.foldio.auth.presentation.onboarding.OnboardingViewModel
import com.plcoding.foldio.auth.presentation.passwordreset.ForgotPasswordViewModel
import com.plcoding.foldio.auth.presentation.passwordreset.ResetPasswordViewModel
import com.plcoding.foldio.auth.presentation.register.RegisterViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.qualifier.named
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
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
    single<AuthRepository> {
        AuthRepositoryImpl(
            authApiService = get(),
            sessionManager = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
        )
    }

    // Presentation layer
    // MainViewModel — root session gate, lives here alongside auth for DI convenience.
    // Move to a dedicated appModule if Wave 2 adds more root-level state.
    viewModelOf(::MainViewModel)
    viewModelOf(::LoginViewModel)
    viewModelOf(::RegisterViewModel)
    viewModelOf(::OnboardingViewModel)
    viewModelOf(::ForgotPasswordViewModel)
    // ResetPasswordViewModel takes a runtime token from the deep link, so we use
    // the `viewModel { }` builder with parametersOf instead of viewModelOf.
    viewModel { params ->
        ResetPasswordViewModel(
            token = params.getOrNull<String>(),
            authRepository = get(),
        )
    }
}
