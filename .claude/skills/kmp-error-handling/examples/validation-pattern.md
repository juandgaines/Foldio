# KMP Custom Validation Error Pattern

Complete example of creating feature-specific validation errors and integrating with ViewModels.

## Step 1: Define Custom Validation Error

File: `auth/domain/src/commonMain/kotlin/com/yourcompany/auth/domain/validation/AuthValidationError.kt`

```kotlin
package com.yourcompany.auth.domain.validation

import com.yourcompany.core.domain.util.Error

sealed interface AuthValidationError : Error {
    enum class EmailError : AuthValidationError {
        EMPTY,
        INVALID_FORMAT,
        TOO_LONG
    }

    enum class PasswordError : AuthValidationError {
        EMPTY,
        TOO_SHORT,
        MISSING_UPPERCASE,
        MISSING_DIGIT
    }

    enum class ConfirmPasswordError : AuthValidationError {
        DOES_NOT_MATCH
    }
}
```

## Step 2: Create Validator Class

File: `auth/domain/src/commonMain/kotlin/com/yourcompany/auth/domain/validation/AuthValidator.kt`

```kotlin
package com.yourcompany.auth.domain.validation

import com.yourcompany.core.domain.util.Result

private val EMAIL_REGEX = Regex(
    "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}$"
)

class AuthValidator {
    fun validateEmail(email: String): Result<Unit, AuthValidationError.EmailError> {
        return when {
            email.isBlank() -> Result.Failure(AuthValidationError.EmailError.EMPTY)
            !email.matches(EMAIL_REGEX) -> Result.Failure(AuthValidationError.EmailError.INVALID_FORMAT)
            email.length > 254 -> Result.Failure(AuthValidationError.EmailError.TOO_LONG)
            else -> Result.Success(Unit)
        }
    }

    fun validatePassword(password: String): Result<Unit, AuthValidationError.PasswordError> {
        return when {
            password.isBlank() -> Result.Failure(AuthValidationError.PasswordError.EMPTY)
            password.length < 8 -> Result.Failure(AuthValidationError.PasswordError.TOO_SHORT)
            !password.any { it.isUpperCase() } -> Result.Failure(AuthValidationError.PasswordError.MISSING_UPPERCASE)
            !password.any { it.isDigit() } -> Result.Failure(AuthValidationError.PasswordError.MISSING_DIGIT)
            else -> Result.Success(Unit)
        }
    }

    fun validatePasswordMatch(
        password: String,
        confirmPassword: String
    ): Result<Unit, AuthValidationError.ConfirmPasswordError> {
        return if (password == confirmPassword) {
            Result.Success(Unit)
        } else {
            Result.Failure(AuthValidationError.ConfirmPasswordError.DOES_NOT_MATCH)
        }
    }
}
```

## Step 3: Map Validation Errors to UiText

File: `auth/presentation/src/commonMain/kotlin/com/yourcompany/auth/presentation/util/AuthValidationErrorToUiText.kt`

```kotlin
package com.yourcompany.auth.presentation.util

import com.yourcompany.auth.domain.validation.AuthValidationError
import com.yourcompany.core.presentation.UiText
import com.yourcompany.auth.presentation.R.string as StringRes

fun AuthValidationError.toUiText(): UiText {
    return when(this) {
        AuthValidationError.EmailError.EMPTY ->
            UiText.Resource(StringRes.error_email_empty)
        AuthValidationError.EmailError.INVALID_FORMAT ->
            UiText.Resource(StringRes.error_email_invalid)
        AuthValidationError.EmailError.TOO_LONG ->
            UiText.Resource(StringRes.error_email_too_long)
        AuthValidationError.PasswordError.EMPTY ->
            UiText.Resource(StringRes.error_password_empty)
        AuthValidationError.PasswordError.TOO_SHORT ->
            UiText.Resource(StringRes.error_password_too_short)
        AuthValidationError.PasswordError.MISSING_UPPERCASE ->
            UiText.Resource(StringRes.error_password_missing_uppercase)
        AuthValidationError.PasswordError.MISSING_DIGIT ->
            UiText.Resource(StringRes.error_password_missing_digit)
        AuthValidationError.ConfirmPasswordError.DOES_NOT_MATCH ->
            UiText.Resource(StringRes.error_passwords_dont_match)
    }
}
```

## Step 4: ViewModel with Validation + API Call Chain

File: `auth/presentation/src/commonMain/kotlin/com/yourcompany/auth/presentation/register/RegisterViewModel.kt`

```kotlin
package com.yourcompany.auth.presentation.register

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yourcompany.auth.domain.auth.AuthService
import com.yourcompany.auth.domain.validation.AuthValidator
import com.yourcompany.auth.presentation.util.toUiText
import com.yourcompany.core.domain.util.onFailure
import com.yourcompany.core.domain.util.onSuccess
import com.yourcompany.core.presentation.util.toUiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class RegisterViewModel(
    private val authService: AuthService,
    private val validator: AuthValidator
) : ViewModel() {

    private val _state = MutableStateFlow(RegisterState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<RegisterEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: RegisterAction) {
        when(action) {
            is RegisterAction.EmailChanged -> {
                _state.update { it.copy(email = action.email) }
            }
            is RegisterAction.PasswordChanged -> {
                _state.update { it.copy(password = action.password) }
            }
            is RegisterAction.ConfirmPasswordChanged -> {
                _state.update { it.copy(confirmPassword = action.confirmPassword) }
            }
            RegisterAction.Register -> submitRegister()
            else -> Unit
        }
    }

    private fun submitRegister() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }

            val currentState = _state.value

            // Step 1: Validate email
            val emailValidation = validator.validateEmail(currentState.email)
            if (emailValidation is com.yourcompany.core.domain.util.Result.Failure) {
                _state.update { it.copy(
                    emailError = emailValidation.error.toUiText(),
                    isLoading = false
                )}
                return@launch
            }

            // Step 2: Validate password
            val passwordValidation = validator.validatePassword(currentState.password)
            if (passwordValidation is com.yourcompany.core.domain.util.Result.Failure) {
                _state.update { it.copy(
                    passwordError = passwordValidation.error.toUiText(),
                    isLoading = false
                )}
                return@launch
            }

            // Step 3: Validate password match
            val confirmValidation = validator.validatePasswordMatch(
                currentState.password,
                currentState.confirmPassword
            )
            if (confirmValidation is com.yourcompany.core.domain.util.Result.Failure) {
                _state.update { it.copy(
                    confirmPasswordError = confirmValidation.error.toUiText(),
                    isLoading = false
                )}
                return@launch
            }

            // Step 4: Call API (all validations passed)
            authService.register(
                email = currentState.email,
                password = currentState.password
            )
                .onSuccess { user ->
                    _state.update { it.copy(isLoading = false) }
                    eventChannel.send(RegisterEvent.RegistrationSuccess(user.id))
                }
                .onFailure { error ->
                    _state.update { it.copy(
                        serverError = error.toUiText(),
                        isLoading = false
                    )}
                }
        }
    }
}

// State
data class RegisterState(
    val email: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    val confirmPasswordError: UiText? = null,
    val serverError: UiText? = null,
    val isLoading: Boolean = false
)

// Actions
sealed interface RegisterAction {
    data class EmailChanged(val email: String) : RegisterAction
    data class PasswordChanged(val password: String) : RegisterAction
    data class ConfirmPasswordChanged(val confirmPassword: String) : RegisterAction
    data object Register : RegisterAction
}

// Events
sealed interface RegisterEvent {
    data class RegistrationSuccess(val userId: String) : RegisterEvent
}
```

## Step 5: Koin Registration

File: `auth/domain/src/commonMain/kotlin/com/yourcompany/auth/domain/di/AuthDomainModule.kt`

```kotlin
package com.yourcompany.auth.domain.di

import com.yourcompany.auth.domain.validation.AuthValidator
import org.koin.dsl.module

val authDomainModule = module {
    single { AuthValidator() }
}
```

## Multiple Validation Errors Pattern

For cases where you want to collect all validation errors at once:

```kotlin
private fun submitRegister() {
    viewModelScope.launch {
        _state.update { it.copy(isLoading = true) }

        val currentState = _state.value
        val errors = mutableMapOf<String, UiText>()

        // Collect all validation errors
        validator.validateEmail(currentState.email)
            .onFailure { errors["email"] = it.toUiText() }

        validator.validatePassword(currentState.password)
            .onFailure { errors["password"] = it.toUiText() }

        validator.validatePasswordMatch(currentState.password, currentState.confirmPassword)
            .onFailure { errors["confirm"] = it.toUiText() }

        // If any errors, show them all at once
        if (errors.isNotEmpty()) {
            _state.update { it.copy(
                emailError = errors["email"],
                passwordError = errors["password"],
                confirmPasswordError = errors["confirm"],
                isLoading = false
            )}
            return@launch
        }

        // No validation errors, proceed with API call
        authService.register(currentState.email, currentState.password)
            .onSuccess { user ->
                eventChannel.send(RegisterEvent.RegistrationSuccess(user.id))
            }
            .onFailure { error ->
                _state.update { it.copy(serverError = error.toUiText()) }
            }
    }
}
```
