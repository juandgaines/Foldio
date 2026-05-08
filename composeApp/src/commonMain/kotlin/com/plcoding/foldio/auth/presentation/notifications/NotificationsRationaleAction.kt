package com.plcoding.foldio.auth.presentation.notifications

sealed interface NotificationsRationaleAction {
    data object OnAllowClick : NotificationsRationaleAction
    data object OnNotNowClick : NotificationsRationaleAction
}
