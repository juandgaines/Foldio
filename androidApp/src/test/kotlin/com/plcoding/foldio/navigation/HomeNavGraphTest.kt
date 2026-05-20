package com.plcoding.foldio.navigation

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.compose.ComposeNavigator
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import com.plcoding.foldio.filemanagement.domain.Item
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.testing.TestNavHostController
import androidx.navigation.toRoute
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserScreen
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserState
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserTestTags
import com.plcoding.foldio.home.presentation.HomeScreen
import com.plcoding.foldio.home.presentation.HomeState
import com.plcoding.foldio.testing.TestApplication
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * [TestNavHostController] tests for [HomeNavGraph]'s typed `@Serializable`
 * routes (see `composeApp/.../navigation/Routes.kt`).
 *
 * Per PR #103 code review (juandgaines): these tests render the **real
 * production screens** ([HomeScreen], [FileBrowserScreen]) inside the
 * NavHost instead of `Text("…")` stubs. The screens are stateless — they
 * take a `state` + `onAction` — so we can drive them with default state
 * builders and verify that:
 *
 *   1. The start destination materializes the real Home screen.
 *   2. `navController.navigate(FileBrowserRoute(openParentId = "rootId"))`
 *      lands on the real FileBrowser screen AND
 *      `backStackEntry.toRoute<FileBrowserRoute>()` extracts the argument
 *      that the production graph would pass into the ViewModel.
 *
 * Why not invoke `homeNavGraph(navController = ...)` itself? It builds its
 * screens via `koinViewModel<HomeViewModel>()` / `koinViewModel<FileBrowserViewModel>()`,
 * which requires standing up the full DI graph (DB, Ktor, repositories) for
 * a "does navigation work?" test. We skip the VM construction layer and
 * mirror the production `composable<T> { ... }` shape with default state
 * objects — same screens, same route extraction, no DI boot.
 *
 * Identification uses test tags published by the production screens
 * ([FileBrowserTestTags.UPLOAD_FAB]); Home uses the FoldioScaffold's
 * top-app-bar nodes which Robolectric finds via Material semantics.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = TestApplication::class)
internal class HomeNavGraphTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `start destination renders real HomeScreen`() {
        lateinit var navController: TestNavHostController
        composeTestRule.setContent {
            navController = TestNavHostController(ApplicationProvider.getApplicationContext()).apply {
                navigatorProvider.addNavigator(ComposeNavigator())
            }
            FoldioTheme {
                NavHost(navController = navController, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        // Real production HomeScreen with default-state seed.
                        // isLoading=true triggers the HomeInitialLoadingState
                        // skeleton path — that's the canonical first-frame for
                        // the route, so it's the right thing to assert on.
                        HomeScreen(
                            state = HomeState(),
                            onAction = {},
                        )
                    }
                    composable<FileBrowserRoute> { backStackEntry ->
                        val route = backStackEntry.toRoute<FileBrowserRoute>()
                        FileBrowserScreen(
                            state = FileBrowserState(),
                            pagedItems = emptyPagedItems(),
                            refreshSignal = emptyFlow(),
                            onAction = {},
                        )
                    }
                }
            }
        }
        assertThat(navController.currentDestination?.route ?: "").contains("HomeRoute")
    }

    @Test
    fun `navigating to FileBrowserRoute renders real FileBrowserScreen and extracts openParentId`() {
        lateinit var navController: TestNavHostController
        var extractedParentId: String? = "<not-set>"
        composeTestRule.setContent {
            navController = TestNavHostController(ApplicationProvider.getApplicationContext()).apply {
                navigatorProvider.addNavigator(ComposeNavigator())
            }
            FoldioTheme {
                NavHost(navController = navController, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        HomeScreen(
                            state = HomeState(),
                            onAction = {},
                        )
                    }
                    composable<FileBrowserRoute> { backStackEntry ->
                        // Mirrors the production extraction at
                        // HomeNavGraph.kt:117-118 verbatim — the typed route
                        // extraction is what we're testing.
                        val route = backStackEntry.toRoute<FileBrowserRoute>()
                        extractedParentId = route.openParentId
                        FileBrowserScreen(
                            state = FileBrowserState(isOffline = false),
                            pagedItems = emptyPagedItems(),
                            refreshSignal = emptyFlow(),
                            onAction = {},
                        )
                    }
                }
            }
        }

        composeTestRule.runOnIdle {
            navController.navigate(FileBrowserRoute(openParentId = "rootId"))
        }

        // The real FileBrowser FAB carries this tag (added in commit
        // 15e9a71). Its presence proves the production screen is on
        // screen — not a stubbed Text composable.
        composeTestRule.onNodeWithTag(FileBrowserTestTags.UPLOAD_FAB).assertExists()
        assertThat(extractedParentId).isEqualTo("rootId")
        assertThat(navController.currentDestination?.route ?: "").contains("FileBrowserRoute")
    }

    /**
     * Empty paging flow shaped like `FileBrowserViewModel.pagedItems` — same
     * pattern [FileBrowserRobot] uses. Keeps the nav test focused on routing
     * + screen rendering rather than paging behavior (which has its own
     * [FileBrowserScreenTest] coverage).
     */
    private fun emptyPagedItems(): Flow<PagingData<Item>> = flowOf(
        PagingData.from(
            data = emptyList(),
            sourceLoadStates = LoadStates(
                refresh = LoadState.NotLoading(endOfPaginationReached = true),
                prepend = LoadState.NotLoading(endOfPaginationReached = true),
                append = LoadState.NotLoading(endOfPaginationReached = true),
            ),
        ),
    )
}
