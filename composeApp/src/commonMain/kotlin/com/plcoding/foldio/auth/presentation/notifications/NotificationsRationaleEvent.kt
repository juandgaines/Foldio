package com.plcoding.foldio.auth.presentation.notifications

sealed interface NotificationsRationaleEvent {
    /** User accepted the rationale → screen drives MoKo's request. */
    data object RequestPermission : NotificationsRationaleEvent
    /** Either CTA finished + pref marked seen → screen pops the route. */
    data object Dismissed : NotificationsRationaleEvent
}
