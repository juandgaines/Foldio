package com.plcoding.foldio.auth.platform

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class AuthDeepLinkRouterTest {

    @Test
    fun `replays the last link to a late collector for cold-start bridge`() = runTest {
        val router = AuthDeepLinkRouter()
        router.emit(AuthDeepLink.PasswordChangeConfirm("tok"))

        val received = router.events.first()

        assertEquals(AuthDeepLink.PasswordChangeConfirm("tok"), received)
    }

    @Test
    fun `consume clears the replay so a re-subscribing collector receives nothing`() = runTest {
        val router = AuthDeepLinkRouter()
        router.emit(AuthDeepLink.PasswordChangeConfirm("tok"))
        router.events.first() // first collector handles it
        router.consume()

        // A collector that re-subscribes (e.g. on rotation) must NOT re-receive it.
        val next = withTimeoutOrNull(50) { router.events.first() }

        assertNull(next)
    }
}
