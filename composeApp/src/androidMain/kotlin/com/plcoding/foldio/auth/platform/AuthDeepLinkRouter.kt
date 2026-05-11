package com.plcoding.foldio.auth.platform

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

class AuthDeepLinkRouter {

    private val _events = MutableSharedFlow<AuthDeepLink>(
        replay = 1,
        extraBufferCapacity = 4,
    )
    val events: SharedFlow<AuthDeepLink> = _events.asSharedFlow()

    fun emit(link: AuthDeepLink) {
        _events.tryEmit(link)
    }
}
