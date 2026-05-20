package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.testing.robot.Robot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Robot for [FileBrowserScreen].
 *
 * The Screen requires `pagedItems: Flow<PagingData<Item>>` and a
 * `refreshSignal: Flow<Unit>` because the list is collected via Paging 3,
 * not held on [FileBrowserState]. To keep tests deterministic, the robot
 * builds the paging stream from a plain `List<Item>` (or `emptyList()` for
 * the empty-state branch) using [PagingData.from] with `endOfPaginationReached = true`
 * on all three load-state axes — this matches the convention already in use
 * by the screenshot tests in `FileManagementScreenshots.kt` so the previewed
 * and unit-tested UIs end up rendering the same branch.
 */
internal class FileBrowserRobot(
    composeTestRule: ComposeContentTestRule,
) : Robot(composeTestRule) {

    /**
     * Render the FileBrowser screen wrapped in [FoldioTheme]. Pass
     * [items] = null for the structural empty-state render; pass a list to
     * exercise the populated-list branch. The screen takes a `Flow<PagingData<Item>>`
     * so we wrap the data in [PagingData.from] with terminal load states.
     */
    fun setContent(
        state: FileBrowserState,
        items: List<Item>? = null,
        onAction: (FileBrowserAction) -> Unit = {},
    ) = apply {
        val pagingFlow: Flow<PagingData<Item>> = flowOf(
            PagingData.from(
                data = items ?: emptyList(),
                sourceLoadStates = LoadStates(
                    refresh = LoadState.NotLoading(endOfPaginationReached = true),
                    prepend = LoadState.NotLoading(endOfPaginationReached = true),
                    append = LoadState.NotLoading(endOfPaginationReached = true),
                ),
            ),
        )
        composeTestRule.setContent {
            FoldioTheme {
                FileBrowserScreen(
                    state = state,
                    pagedItems = pagingFlow,
                    refreshSignal = emptyFlow(),
                    onAction = onAction,
                    snackbarHostState = remember { SnackbarHostState() },
                )
            }
        }
    }

    // ---- Affordance helpers --------------------------------------------------

    fun assertFabVisible() = apply { assertTagVisible(FileBrowserTestTags.UPLOAD_FAB) }
    fun assertFabHidden() = apply { assertTagHidden(FileBrowserTestTags.UPLOAD_FAB) }
    fun clickFab() = apply { clickTag(FileBrowserTestTags.UPLOAD_FAB) }

    fun assertItemVisible(name: String) = apply { assertTextVisible(name) }
    fun assertEmptyStateVisible() = apply { assertTextVisible("No files yet") }
}
