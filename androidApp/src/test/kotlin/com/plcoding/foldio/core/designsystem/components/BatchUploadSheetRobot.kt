package com.plcoding.foldio.core.designsystem.components

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadState
import com.plcoding.foldio.filemanagement.presentation.browser.UploadRowState
import com.plcoding.foldio.filemanagement.presentation.browser.UploadRowStatus
import com.plcoding.foldio.testing.robot.Robot

/**
 * R5.2d — Robot for [BatchUploadSheetContent]. We exercise the inner content
 * composable rather than the modal-bottom-sheet wrapper because Robolectric +
 * Compose does not paint `ModalBottomSheet` reliably (no real window scrim).
 * The inner content is what production renders inside the sheet, so the
 * coverage is equivalent for our purposes (header chrome + row layout +
 * action button visibility).
 *
 * Each test gets its own action-record list so we can assert that a tap on
 * Cancel All / Retry / Cancel / Dismiss actually invokes the expected
 * callback with the expected uploadId.
 */
internal class BatchUploadSheetRobot(
    composeTestRule: ComposeContentTestRule,
) : Robot(composeTestRule) {

    val cancelAllCalls = mutableListOf<Unit>()
    val cancelRowCalls = mutableListOf<String>()
    val retryCalls = mutableListOf<String>()
    val dismissCalls = mutableListOf<Unit>()

    fun setContent(rows: List<UploadRowState>, isVisible: Boolean = true) = apply {
        val state = BatchUploadState.fromRows(
            rows = rows.associateBy { it.uploadId },
            isVisible = isVisible,
        )
        composeTestRule.setContent {
            FoldioTheme {
                BatchUploadSheetContent(
                    state = state,
                    onCancelAll = { cancelAllCalls += Unit },
                    onCancelRow = { id -> cancelRowCalls += id },
                    onRetry = { id -> retryCalls += id },
                    onDismiss = { dismissCalls += Unit },
                )
            }
        }
    }

    // ---- Affordance assertions / actions -----------------------------------

    fun assertAggregateLineVisible() = apply {
        assertTagVisible(BatchUploadSheetTags.HEADER_AGGREGATE)
    }

    fun assertCancelAllVisible() = apply {
        assertTagVisible(BatchUploadSheetTags.CANCEL_ALL)
    }

    fun assertCancelAllHidden() = apply {
        assertTagHidden(BatchUploadSheetTags.CANCEL_ALL)
    }

    fun assertDismissVisible() = apply {
        assertTagVisible(BatchUploadSheetTags.DISMISS)
    }

    fun clickCancelAll() = apply { clickTag(BatchUploadSheetTags.CANCEL_ALL) }
    fun clickDismiss() = apply { clickTag(BatchUploadSheetTags.DISMISS) }

    fun assertRowVisible(uploadId: String) = apply {
        assertTagVisible(BatchUploadSheetTags.row(uploadId))
    }

    fun clickRowCancel(uploadId: String) = apply {
        clickTag(BatchUploadSheetTags.cancel(uploadId))
    }

    fun clickRowRetry(uploadId: String) = apply {
        clickTag(BatchUploadSheetTags.retry(uploadId))
    }

    fun assertRowCancelHidden(uploadId: String) = apply {
        assertTagHidden(BatchUploadSheetTags.cancel(uploadId))
    }

    fun assertRowRetryVisible(uploadId: String) = apply {
        assertTagVisible(BatchUploadSheetTags.retry(uploadId))
    }

    fun assertRowRetryHidden(uploadId: String) = apply {
        assertTagHidden(BatchUploadSheetTags.retry(uploadId))
    }
}

/** Test-only helpers to build common row states without the noise of the data class. */
internal fun queuedRow(id: String, name: String = "$id.bin"): UploadRowState =
    UploadRowState(id, name, 0f, UploadRowStatus.Queued)

internal fun uploadingRow(id: String, fraction: Float, name: String = "$id.bin"): UploadRowState =
    UploadRowState(id, name, fraction, UploadRowStatus.Uploading)

internal fun doneRow(id: String, name: String = "$id.bin"): UploadRowState =
    UploadRowState(id, name, 1f, UploadRowStatus.Done)

internal fun failedRow(id: String, fraction: Float = 0.5f, name: String = "$id.bin"): UploadRowState =
    UploadRowState(id, name, fraction, UploadRowStatus.Failed)
