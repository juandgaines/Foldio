package com.plcoding.foldio.core.data.network

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Regression test for issue #193: the offline banner flickered because a brief `false` during a
 * network transition was surfaced immediately. [debounceFallingEdge] must:
 *  - surface `true` (back online) immediately,
 *  - delay `false` (gone offline) by the window, and
 *  - collapse a `true → false → true` flicker within the window to a single sustained `true`.
 *
 * A naive pass-through (no debounce) fails [falling edge within the window is suppressed] and
 * [falling edge after the window surfaces false at the right time].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DebounceFallingEdgeTest {

    private val window = 2.seconds

    @Test
    fun `rising edge is surfaced immediately`() = runTest {
        val source = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)
        source.debounceFallingEdge(window).test {
            source.emit(true)
            assertEquals(true, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `falling edge within the window is suppressed - no banner flicker`() = runTest {
        val source = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)
        source.debounceFallingEdge(window).test {
            source.emit(true)
            assertEquals(true, awaitItem())

            // Transition flicker: brief offline, then back online before the window elapses.
            source.emit(false)
            advanceTimeBy(1.seconds) // < window — pending `false` not yet due
            source.emit(true)        // cancels the pending `false`

            // Stayed `true` the whole time — no `false` ever reaches collectors.
            advanceTimeBy(3.seconds)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `falling edge after the window surfaces false - real outage`() = runTest {
        val source = MutableSharedFlow<Boolean>(extraBufferCapacity = 8)
        source.debounceFallingEdge(window).test {
            source.emit(true)
            assertEquals(true, awaitItem())

            source.emit(false)
            advanceTimeBy(window - 100.milliseconds)
            expectNoEvents()                 // must NOT fire before the window — pins the delay
            advanceTimeBy(200.milliseconds)  // now past the window
            assertEquals(false, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }
}
