package com.plcoding.foldio.core.designsystem.components

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.semantics.SemanticsProperties
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Cross-platform Compose UI tests for the [FoldioFab] design-system atom.
 *
 * Lives in `commonTest` and uses [runComposeUiTest] from Compose Multiplatform
 * so the same test exercises the atom on every KMP target (Android JVM +
 * iosSimulatorArm64). When iOS link blockers are resolved this provides
 * cross-platform coverage for "click works / disabled state ignores click"
 * without duplicating the test on each platform.
 *
 * Pattern reference: kmp-design-system + kmp-compose-screenshot skills. The
 * FAB is the canonical example because:
 *  - It exposes [Role.Button] semantics (deterministic node lookup).
 *  - It has a `contentDescription` from `Res.string.action_add` (the default
 *    icon), giving us a stable accessibility-driven selector.
 *  - It already implements the "enabled = false ignores click" contract that
 *    DS atoms in this project are expected to provide.
 */
@OptIn(ExperimentalTestApi::class)
class FoldioFabTest {

    @Test
    fun clickFiresOnClickWhenEnabled() = runComposeUiTest {
        var clicked = false
        setContent {
            FoldioTheme {
                FoldioFab(onClick = { clicked = true })
            }
        }
        // Default icon ships with contentDescription = "Add" via Res.string.action_add.
        onNodeWithContentDescription("Add").performClick()
        assertTrue(clicked, "Expected onClick to fire when enabled")
    }

    @Test
    fun disabledFabIgnoresClick() = runComposeUiTest {
        var clicked = false
        setContent {
            FoldioTheme {
                FoldioFab(onClick = { clicked = true }, enabled = false)
            }
        }
        onNodeWithContentDescription("Add").performClick()
        assertFalse(clicked, "Expected onClick NOT to fire when disabled")
    }

    @Test
    fun fabExposesButtonRole() = runComposeUiTest {
        setContent {
            FoldioTheme {
                FoldioFab(onClick = {})
            }
        }
        onNodeWithContentDescription("Add").assert(hasRole(Role.Button))
    }
}

/**
 * Minimal Role matcher — `androidx.compose.ui.test.hasRole` is JVM-only; for
 * commonTest we hand-roll a [SemanticsMatcher] against
 * [SemanticsProperties.Role].
 */
private fun hasRole(role: Role): SemanticsMatcher =
    SemanticsMatcher("Role == $role") { node ->
        node.config.getOrNull(SemanticsProperties.Role) == role
    }

/** Helper for nullable SemanticsConfiguration reads. */
private fun <T> androidx.compose.ui.semantics.SemanticsConfiguration.getOrNull(
    key: androidx.compose.ui.semantics.SemanticsPropertyKey<T>,
): T? = if (contains(key)) get(key) else null
