package com.plcoding.foldio.auth.presentation.passwordchangeconfirm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.presentation.toAuthUiText
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.isRetryable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UPG-001 phase 2 — sessionless password change confirm.
 *
 * Auto-action on [onStart]: posts `/auth/password-change/confirm` with the
 * deep-link [token]. On 204 the repository clears the local session + master
 * key (per resolved GAP-B), and the screen routes to Login.
 */
class PasswordChangeConfirmViewModel(
    private val token: String?,
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(PasswordChangeConfirmState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<PasswordChangeConfirmEvent>()
    val events = eventChannel.receiveAsFlow()

    private var hasStarted = false

    /**
     * Called from `LaunchedEffect(Unit)` in the screen composable.
     * Idempotent so configuration changes don't double-fire the network call.
     */
    fun onStart() {
        if (hasStarted) return
        hasStarted = true
        confirm()
    }

    fun onAction(action: PasswordChangeConfirmAction) {
        when (action) {
            PasswordChangeConfirmAction.OnSignInClick,
            PasswordChangeConfirmAction.OnRequestNewLinkClick -> {
                viewModelScope.launch {
                    eventChannel.send(PasswordChangeConfirmEvent.NavigateToLogin)
                }
            }
            PasswordChangeConfirmAction.OnRetryClick -> {
                _state.update { it.copy(stage = PasswordChangeConfirmState.Stage.InProgress) }
                confirm()
            }
        }
    }

    private fun confirm() {
        // Malformed link — `null` or blank token never made it to the server.
        // UPG-001-044 requires graceful failure rather than a crash.
        val safeToken = token?.takeIf { it.isNotBlank() }
        if (safeToken == null) {
            _state.update { it.copy(stage = PasswordChangeConfirmState.Stage.InvalidToken) }
            return
        }

        viewModelScope.launch {
            val result: EmptyResult<DataError> = authRepository.confirmPasswordChange(safeToken)

            when (result) {
                is Result.Success -> {
                    _state.update { it.copy(stage = PasswordChangeConfirmState.Stage.Success) }
                }
                is Result.Failure -> {
                    val isInvalidToken = result.error is AuthError.InvalidPasswordChangeToken ||
                        result.error == DataError.Remote.UNAUTHORIZED ||
                        result.error == DataError.Remote.BAD_REQUEST
                    if (isInvalidToken) {
                        _state.update {
                            it.copy(stage = PasswordChangeConfirmState.Stage.InvalidToken)
                        }
                    } else {
                        _state.update { it.copy(stage = PasswordChangeConfirmState.Stage.Error) }
                        eventChannel.send(
                            PasswordChangeConfirmEvent.ShowError(
                                error = result.error.toAuthUiText(),
                                isRetryable = result.error.isRetryable(),
                            )
                        )
                    }
                }
            }
        }
    }
}
