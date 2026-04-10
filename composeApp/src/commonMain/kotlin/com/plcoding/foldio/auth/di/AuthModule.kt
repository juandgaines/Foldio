package com.plcoding.foldio.auth.di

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
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Koin module for the authentication feature (Steps 1.1 + 1.2 + 1.3).
 *
 * SecureTokenStorage is registered in the platform modules because its constructor
 * signature differs between Android (DataStore + CryptoProvider) and iOS (dispatchers
 * only) — see `core/di/PlatformModule.android.kt` and `PlatformModule.ios.kt`.
 */
val authModule = module {
    // Data layer
    singleOf(::SessionManagerImpl) bind SessionManager::class
    singleOf(::AuthApiService)
    singleOf(::AuthRepositoryImpl) bind AuthRepository::class

    // Presentation layer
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
