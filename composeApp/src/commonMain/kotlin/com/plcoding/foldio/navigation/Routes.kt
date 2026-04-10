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
data object PasswordResetRoute

// Home screen routes
@Serializable
data object FileBrowserRoute

@Serializable
data object RecentsRoute

@Serializable
data object SettingsRoute
