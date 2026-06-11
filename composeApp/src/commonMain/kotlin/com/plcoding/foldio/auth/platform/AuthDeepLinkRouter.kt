package com.plcoding.foldio.auth.platform

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Process-wide router for auth deep-links emitted by platform code.
 *
 *  - Android: `MainActivity.onCreate` / `onNewIntent` parse the launching intent via
 *    `DeepLinkHandler.parse(intent)` and call [emit] when a recognised auth URL arrives.
 *  - iOS: `AppDelegate.application(_:open:options:)` and `SceneDelegate.scene(_:openURLContexts:)`
 *    forward URLs into Kotlin via the iOS-side bridge which calls [emit].
 *
 * `replay = 1` so a deep link delivered before [App] starts collecting (cold-start)
 * is still observed when the collector subscribes. `extraBufferCapacity = 4` covers
 * the rare case where a user taps multiple links in quick succession.
 */
class AuthDeepLinkRouter {

    private val _events = MutableSharedFlow<AuthDeepLink>(
        replay = 1,
        extraBufferCapacity = 4,
    )
    val events: SharedFlow<AuthDeepLink> = _events.asSharedFlow()

    fun emit(link: AuthDeepLink) {
        _events.tryEmit(link)
    }

    /** Clears the replay cache after a link is handled so a re-subscribing collector (e.g. on rotation) doesn't re-receive and re-navigate. */
    fun consume() {
        _events.resetReplayCache()
    }
}
