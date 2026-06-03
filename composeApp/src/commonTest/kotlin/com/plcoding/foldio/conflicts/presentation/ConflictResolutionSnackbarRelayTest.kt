package com.plcoding.foldio.conflicts.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.presentation.util.UiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Covers EXT-020: when `trySend` fails because the channel is closed, the
 * relay must observe the [kotlinx.coroutines.channels.ChannelResult] and log
 * a warning through [FoldioLogger] so the otherwise-silent drop becomes
 * diagnosable. See `docs/reviews/w5-prime-conflicts-external-review.md`.
 */
class ConflictResolutionSnackbarRelayTest {

    @Test
    fun sendOnClosedChannelLogsWarningInsteadOfFailingSilently() = runTest {
        val logger = RecordingFoldioLogger()
        // Use the test-only constructor seam to inject a channel we control,
        // then close it before any send. `trySend` on a closed channel
        // returns `ChannelResult.Failed` (closed-for-send), which routes
        // through the `onFailure` branch under test.
        val channel = Channel<ConflictSnackbarRelay.Event>(capacity = Channel.BUFFERED)
        val relay = ConflictResolutionSnackbarRelay(logger = logger, channel = channel)
        channel.close()

        relay.send(
            message = UiText.DynamicString("dropped"),
            kind = FoldioSnackbarKind.SUCCESS,
        )

        assertEquals(1, logger.warnings.size, "expected one warn entry for the dropped send")
        val entry = logger.warnings.single()
        assertEquals("ConflictSnackbarRelay", entry.tag)
        assertTrue(
            entry.message.contains("Dropped conflict-resolution snackbar"),
            "warn message should describe the drop; was: ${entry.message}",
        )
    }

    @Test
    fun sendOnOpenChannelDoesNotLog() = runTest {
        val logger = RecordingFoldioLogger()
        val relay = ConflictResolutionSnackbarRelay(logger = logger)

        relay.send(
            message = UiText.DynamicString("ok"),
            kind = FoldioSnackbarKind.SUCCESS,
        )

        assertTrue(logger.warnings.isEmpty(), "open channel should not log a drop")
    }

    private data class WarnEntry(
        val tag: String,
        val message: String,
        val throwable: Throwable?,
    )

    private class RecordingFoldioLogger : FoldioLogger {
        val warnings = mutableListOf<WarnEntry>()
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) {
            warnings += WarnEntry(tag, message, throwable)
        }

        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }
}
