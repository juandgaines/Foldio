package com.plcoding.foldio.navigation

import kotlinx.serialization.Serializable

// Graph routes
@Serializable
data object AuthGraph

@Serializable
data object HomeGraph

// Auth screen routes
@Serializable
data object LoginRoute

@Serializable
data object RegisterRoute

@Serializable
data object OnboardingRoute

@Serializable
data object ForgotPasswordRoute

/**
 * Reset-password route reached via deep link from the reset email.
 * [token] is nullable — a missing or malformed deep link lands on the screen with
 * `token == null`, which surfaces the invalid-token state immediately (AC-001-051).
 */
@Serializable
data class ResetPasswordRoute(val token: String? = null)

// Home screen routes

/**
 * File browser route.
 *
 * [openParentId] — optional deep-link into a specific folder, set when the user
 * taps a search result or a recents entry (AC-002-057, AC-002-063). The screen's
 * `LaunchedEffect(route.openParentId)` dispatches `FileBrowserAction.OpenFolder`,
 * which fetches the folder item and navigates into it. Defaults to `null` for
 * regular bottom-bar taps, which land at root.
 */
@Serializable
data class FileBrowserRoute(val openParentId: String? = null)

@Serializable
data object RecentsRoute

@Serializable
data object SettingsRoute

@Serializable
data object SearchRoute

@Serializable
data class MovePickerRoute(val itemId: String)
