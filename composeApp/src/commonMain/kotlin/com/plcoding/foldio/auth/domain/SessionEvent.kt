package com.plcoding.foldio.auth.domain

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * One-shot session-lifecycle events emitted by the data layer (specifically
 * [com.plcoding.foldio.auth.data.token.installTokenInterceptor]) for the UI root to
 * observe.
 *
 * The root-level snackbar collects [SessionEventBus.events] and renders the
 * appropriate message before the user is routed to login. Different events map to
 * different copy:
 *  - [TokenReuse] — security-specific banner ("Session terminated due to suspicious activity")
 *  - [InactivityExpired] — gentle timeout ("Session expired due to inactivity")
 *  - [TokenExpired] — neutral ("Please sign in again")
 *  - [TokenInvalid] / [Logout] — silent or generic confirmation
 */
sealed interface SessionEvent {
    object TokenReuse : SessionEvent
    object InactivityExpired : SessionEvent
    object TokenExpired : SessionEvent
    object TokenInvalid : SessionEvent

    /** Generic logout — the user explicitly signed out, nothing to surface. */
    object Logout : SessionEvent
}

/**
 * Single-process, replay-0 SharedFlow used to broadcast [SessionEvent]s from the
 * token interceptor / repository to the App-root snackbar collector.
 *
 * Buffering: the default `extraBufferCapacity = 1` is enough because events are
 * one-shot and the consumer is a long-lived collector on `applicationScope`. We
 * accept that very-rapid back-to-back events may drop the older one rather than
 * suspending the emitter (the interceptor must not block on snackbar consumption).
 */
class SessionEventBus {

    private val _events = MutableSharedFlow<SessionEvent>(
        replay = 0,
        extraBufferCapacity = 1,
    )

    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    fun tryEmit(event: SessionEvent): Boolean = _events.tryEmit(event)
}
