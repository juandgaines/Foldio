package com.plcoding.foldio.filemanagement.presentation.browser

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.testing.TestApplication
import kotlin.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Starter Compose UI tests for [FileBrowserScreen]. Demonstrates the Robot
 * pattern (see [com.plcoding.foldio.testing.robot.Robot] + [FileBrowserRobot])
 * end-to-end:
 *
 *   1. Create a [FileBrowserRobot] backed by [createComposeRule].
 *   2. Call `setContent(...)` with a hand-built `FileBrowserState` and a
 *      list of `Item` rows (or null for the empty-state branch).
 *   3. Chain assertions / interactions; the robot returns `apply { ... }`
 *      so call sites read top-to-bottom.
 *
 * Future feature PRs (W5a, W5b, ...) extend this file (or add a sibling test
 * file per screen) with their own scenarios using the same robot.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestApplication::class)
internal class FileBrowserScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val robot by lazy { FileBrowserRobot(composeTestRule) }

    // Fixed instant so test bodies stay deterministic — matches the
    // FIXED_NOW convention already used by FileManagementScreenshots.kt.
    private val fixedNow = Instant.fromEpochSeconds(1_700_000_000L)

    private fun sampleFile(name: String): Item = Item(
        id = "id-$name",
        name = name,
        type = FileType.REGULAR,
        parentId = null,
        mimeType = "application/pdf",
        sizeBytes = 1_024L,
        currentVersionId = "v1",
        createdAt = fixedNow,
        updatedAt = fixedNow,
    )

    @Test
    fun `empty state renders when paging stream has no items`() {
        robot
            .setContent(state = FileBrowserState())
            .assertEmptyStateVisible()
    }

    @Test
    fun `populated list renders item rows`() {
        val items = listOf(sampleFile("report.pdf"))
        robot
            .setContent(
                state = FileBrowserState(),
                items = items,
            )
            .assertItemVisible("report.pdf")
    }

    @Test
    fun `FAB is hidden in selection mode`() {
        robot
            .setContent(
                state = FileBrowserState(
                    isSelectionMode = true,
                    selectedIds = setOf("id-a"),
                ),
            )
            .assertFabHidden()
    }

    @Test
    fun `FAB click dispatches OnFabClick action`() {
        var lastAction: FileBrowserAction? = null
        robot
            .setContent(
                state = FileBrowserState(isOffline = false),
                onAction = { lastAction = it },
            )
            .assertFabVisible()
            .clickFab()
        assertThat(lastAction).isEqualTo(FileBrowserAction.OnFabClick)
    }
}
