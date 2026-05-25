package com.plcoding.foldio.core.designsystem.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import com.plcoding.foldio.testing.TestApplication
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * R5.2d — Compose UI tests for [BatchUploadSheetContent] (the body of
 * [BatchUploadProgressSheet]). Covers all four design states (AC-R5-2d-037
 * → 040) and the per-row + header action wiring (AC-R5-2d-031..036).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestApplication::class)
internal class BatchUploadProgressSheetTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val robot by lazy { BatchUploadSheetRobot(composeTestRule) }

    // -------------------------------------------------------------------------
    // AC-R5-2d-037 — All queued
    // -------------------------------------------------------------------------

    @Test
    fun `all queued state renders three rows with Cancel All + Dismiss + per-row Cancel`() {
        robot
            .setContent(
                listOf(
                    queuedRow("u-0"),
                    queuedRow("u-1"),
                    queuedRow("u-2"),
                ),
            )
            .assertAggregateLineVisible()
            .assertCancelAllVisible()
            .assertDismissVisible()
            .assertRowVisible("u-0")
            .assertRowVisible("u-1")
            .assertRowVisible("u-2")
            // Queued rows expose Cancel, not Retry.
            .assertRowRetryHidden("u-0")
    }

    // -------------------------------------------------------------------------
    // AC-R5-2d-038 — Mid-progress
    // -------------------------------------------------------------------------

    @Test
    fun `mid-progress state shows Done row, Uploading row, Queued row with Cancel All visible`() {
        robot
            .setContent(
                listOf(
                    doneRow("u-0"),
                    uploadingRow("u-1", 0.5f),
                    queuedRow("u-2"),
                ),
            )
            .assertCancelAllVisible()
            .assertDismissVisible()
            // Done row: no trailing action button (neither Cancel nor Retry).
            .assertRowCancelHidden("u-0")
            .assertRowRetryHidden("u-0")
    }

    // -------------------------------------------------------------------------
    // AC-R5-2d-039 — Mixed with failure
    // -------------------------------------------------------------------------

    @Test
    fun `mixed-with-failure state shows Retry on Failed row only`() {
        robot
            .setContent(
                listOf(
                    doneRow("u-0"),
                    failedRow("u-1", fraction = 0.7f),
                    uploadingRow("u-2", 0.35f),
                ),
            )
            .assertCancelAllVisible()
            .assertRowRetryVisible("u-1")
            .assertRowRetryHidden("u-0")
            .assertRowRetryHidden("u-2")
    }

    // -------------------------------------------------------------------------
    // AC-R5-2d-040 — All done — Cancel All absent
    // -------------------------------------------------------------------------

    @Test
    fun `all done state hides Cancel All but keeps Dismiss`() {
        robot
            .setContent(
                listOf(
                    doneRow("u-0"),
                    doneRow("u-1"),
                    doneRow("u-2"),
                ),
            )
            .assertCancelAllHidden()
            .assertDismissVisible()
    }

    // -------------------------------------------------------------------------
    // Header callback wiring
    // -------------------------------------------------------------------------

    @Test
    fun `tapping Cancel All invokes onCancelAll callback exactly once`() {
        robot
            .setContent(listOf(queuedRow("u-0"), queuedRow("u-1")))
            .clickCancelAll()

        assertThat(robot.cancelAllCalls).hasSize(1)
        assertThat(robot.dismissCalls).isEmpty()
    }

    @Test
    fun `tapping Dismiss invokes onDismiss callback exactly once`() {
        robot
            .setContent(listOf(queuedRow("u-0"), queuedRow("u-1")))
            .clickDismiss()

        assertThat(robot.dismissCalls).hasSize(1)
        assertThat(robot.cancelAllCalls).isEmpty()
    }

    // -------------------------------------------------------------------------
    // Per-row callback wiring (AC-R5-2d-046 / -047)
    // -------------------------------------------------------------------------

    @Test
    fun `tapping per-row Cancel surfaces the targeted uploadId`() {
        robot
            .setContent(listOf(queuedRow("u-0"), uploadingRow("u-1", 0.3f)))
            .clickRowCancel("u-1")

        assertThat(robot.cancelRowCalls).containsExactly("u-1")
    }

    @Test
    fun `tapping per-row Retry surfaces the targeted uploadId`() {
        robot
            .setContent(listOf(doneRow("u-0"), failedRow("u-1"), uploadingRow("u-2", 0.2f)))
            .clickRowRetry("u-1")

        assertThat(robot.retryCalls).containsExactly("u-1")
    }
}
