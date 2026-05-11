package com.plcoding.foldio.auth.presentation.notifications

sealed interface NotificationsRationaleAction {
    data object OnAllowClick : NotificationsRationaleAction
    data object OnNotNowClick : NotificationsRationaleAction
    /** Reported by the Composable after MoKo's PermissionsController returns. */
    data class OnPermissionResult(val granted: Boolean) : NotificationsRationaleAction
}
