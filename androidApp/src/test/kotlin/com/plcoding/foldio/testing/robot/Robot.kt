package com.plcoding.foldio.testing.robot

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick

/**
 * Base Robot for Compose UI tests. Subclass once per screen.
 *
 * Track B (test-infra-compose-navigation) introduces this pattern as the
 * canonical way to express UI assertions in our Compose-on-Robolectric tests
 * (`./gradlew :androidApp:testDebugUnitTest`). Each method returns `apply { ... }`
 * so calls chain like a fluent builder:
 *
 * ```kotlin
 * robot
 *     .setContent(state = FileBrowserState())
 *     .assertEmptyStateVisible()
 *     .clickFab()
 * ```
 *
 * Per the `android-testing` skill: "Use the robot pattern when a screen has
 * 3+ UI test cases, when multiple tests share the same setup/assertion
 * sequences, or when testing complex multi-step user flows." File-browser
 * already crosses every threshold there, so every screen gets a Robot up
 * front rather than being retrofitted later.
 *
 * Subclasses are expected to add screen-specific helpers (e.g. `clickFab()`,
 * `assertItemRowVisible(name)`) that internally delegate to one of the
 * generic helpers below — keep the test bodies readable in business-level
 * vocabulary and contain the Compose-test plumbing inside the robot.
 */
abstract class Robot(
    protected val composeTestRule: ComposeContentTestRule,
) {
    /** Asserts a node with the given user-visible text is on screen. */
    fun assertTextVisible(text: String) = apply {
        composeTestRule.onNodeWithText(text).assertIsDisplayed()
    }

    /** Asserts a node tagged via `Modifier.testTag(tag)` is on screen. */
    fun assertTagVisible(tag: String) = apply {
        composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
    }

    /**
     * Asserts a tagged node is either not in the tree at all, or attached
     * but not measured/displayed. Equivalent to "the user can't see this".
     */
    fun assertTagHidden(tag: String) = apply {
        composeTestRule.onNodeWithTag(tag).assertIsNotDisplayed()
    }

    /** Asserts a node with the given accessibility contentDescription is on screen. */
    fun assertContentDescriptionVisible(description: String) = apply {
        composeTestRule.onNodeWithContentDescription(description).assertIsDisplayed()
    }

    /** Performs a click on a tagged node. */
    fun clickTag(tag: String) = apply {
        composeTestRule.onNodeWithTag(tag).performClick()
    }

    /** Performs a click on a node found by user-visible text. */
    fun clickText(text: String) = apply {
        composeTestRule.onNodeWithText(text).performClick()
    }
}
