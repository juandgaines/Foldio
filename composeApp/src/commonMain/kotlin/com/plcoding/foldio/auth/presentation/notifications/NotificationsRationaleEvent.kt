package com.plcoding.foldio.auth.presentation.notifications

sealed interface NotificationsRationaleEvent {
    data object Dismissed : NotificationsRationaleEvent
}
