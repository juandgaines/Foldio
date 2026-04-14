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
@Serializable
data object FileBrowserRoute

@Serializable
data object RecentsRoute

@Serializable
data object SettingsRoute

@Serializable
data object SearchRoute

@Serializable
data class MovePickerRoute(val itemId: String)
