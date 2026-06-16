package com.plcoding.foldio.auth.presentation.passwordchange

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.UiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_current_password_incorrect
import foldio.composeapp.generated.resources.error_current_password_required
import foldio.composeapp.generated.resources.error_password_requirements
import foldio.composeapp.generated.resources.error_passwords_dont_match
import foldio.composeapp.generated.resources.password_change_save_error
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UPG-001 phase 1 — authenticated password change.
 *
 * Form lifecycle: user enters current/new/confirm; on submit (gated by the
 * passphrase-saved dialog) we call [AuthRepository.changePassword], which is
 * synchronous. On success the VM emits [PasswordChangeEvent.Succeeded] (host
 * shows the "Master password changed" snackbar then pops to Settings); a wrong
 * current password is a field error, any other failure fills the top inline
 * error banner ([PasswordChangeState.inlineError]).
 */
class PasswordChangeViewModel(
    private val authRepository: AuthRepository,
    networkObserver: NetworkObserver,
) : ViewModel() {

    private val _state = MutableStateFlow(PasswordChangeState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<PasswordChangeEvent>()
    val events = eventChannel.receiveAsFlow()

    init {
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)
    }

    fun onAction(action: PasswordChangeAction) {
        when (action) {
            is PasswordChangeAction.OnCurrentPasswordChange -> {
                _state.update {
                    it.copy(
                        currentPassword = action.value,
                        currentPasswordError = null,
                        inlineError = null,
                    )
                }
            }
            is PasswordChangeAction.OnNewPasswordChange -> {
                val rules = AuthValidator.evaluatePasswordRules(action.value)
                _state.update {
                    it.copy(
                        newPassword = action.value,
                        passwordRules = rules,
                        passwordsMatch = AuthValidator.validatePasswordsMatch(
                            password = action.value,
                            confirmPassword = it.confirmPassword,
                        ),
                        newPasswordError = null,
                        confirmPasswordError = null,
                        inlineError = null,
                    )
                }
            }
            is PasswordChangeAction.OnConfirmPasswordChange -> {
                _state.update {
                    it.copy(
                        confirmPassword = action.value,
                        passwordsMatch = AuthValidator.validatePasswordsMatch(
                            password = it.newPassword,
                            confirmPassword = action.value,
                        ),
                        confirmPasswordError = null,
                        inlineError = null,
                    )
                }
            }
            PasswordChangeAction.OnToggleCurrentPasswordVisibility -> {
                _state.update {
                    it.copy(isCurrentPasswordVisible = !it.isCurrentPasswordVisible)
                }
            }
            PasswordChangeAction.OnToggleNewPasswordVisibility -> {
                _state.update {
                    it.copy(isNewPasswordVisible = !it.isNewPasswordVisible)
                }
            }
            PasswordChangeAction.OnToggleConfirmPasswordVisibility -> {
                _state.update {
                    it.copy(isConfirmPasswordVisible = !it.isConfirmPasswordVisible)
                }
            }
            PasswordChangeAction.OnSubmitClick -> requestSubmit()
            PasswordChangeAction.OnDismissInlineError -> {
                _state.update { it.copy(inlineError = null) }
            }
            PasswordChangeAction.OnBackClick -> {
                viewModelScope.launch { eventChannel.send(PasswordChangeEvent.NavigateBack) }
            }
            // FIX-LOOP-5: passphrase-saved gate.
            PasswordChangeAction.OnPassphraseSavedConfirm -> {
                _state.update { it.copy(showPassphraseSavedDialog = false) }
                submit()
            }
            PasswordChangeAction.OnPassphraseSavedDismiss -> {
                _state.update { it.copy(showPassphraseSavedDialog = false) }
            }
        }
    }

    /**
     * First click on the submit CTA — show the passphrase-saved confirmation
     * gate before actually firing the password-change call. The user must
     * acknowledge they have a copy of the new passphrase since the server
     * cannot recover the master key once the new wrappedMasterKey lands.
     */
    private fun requestSubmit() {
        val current = _state.value
        if (current.isLoading || current.isOffline || !current.isFormValid) return
        _state.update { it.copy(showPassphraseSavedDialog = true) }
    }

    private fun submit() {
        val current = _state.value
        if (current.isLoading || current.isOffline || !current.isFormValid) return

        // Inline guards — the CTA's `enabled` already gates these but defense in depth.
        if (current.currentPassword.isBlank()) {
            _state.update {
                it.copy(currentPasswordError = UiText.Resource(Res.string.error_current_password_required))
            }
            return
        }
        if (current.passwordRules.any { !it.passed }) {
            _state.update {
                it.copy(newPasswordError = UiText.Resource(Res.string.error_password_requirements))
            }
            return
        }
        if (!current.passwordsMatch) {
            _state.update {
                it.copy(confirmPasswordError = UiText.Resource(Res.string.error_passwords_dont_match))
            }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, inlineError = null) }

            val result: EmptyResult<DataError> = authRepository.changePassword(
                oldPassword = current.currentPassword,
                newPassword = current.newPassword,
            )

            _state.update { it.copy(isLoading = false) }

            result
                .onSuccess {
                    _state.update {
                        it.copy(currentPassword = "", newPassword = "", confirmPassword = "")
                    }
                    eventChannel.send(PasswordChangeEvent.Succeeded)
                }
                .onFailure { error -> handleFailure(error) }
        }
    }

    private fun handleFailure(error: DataError) {
        when {
            // UPG-001-040: AUTH_INVALID_CREDENTIALS on the current password is a
            // field-level error, not the top banner.
            error is AuthError.InvalidCredentials || error == DataError.Remote.UNAUTHORIZED -> {
                _state.update {
                    it.copy(
                        currentPasswordError = UiText.Resource(
                            Res.string.error_current_password_incorrect
                        ),
                    )
                }
            }
            // Any other save/network failure surfaces in the top inline error
            // banner ("Couldn't save changes…", Figma 1667:10504) rather than a
            // snackbar — the user retries by tapping the CTA again.
            else -> {
                _state.update {
                    it.copy(inlineError = UiText.Resource(Res.string.password_change_save_error))
                }
            }
        }
    }
}
