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

// FIX-LOOP-5: post-login notifications rationale (Figma 1:1387).
@Serializable
data object NotificationsRationaleRoute

/**
 * UPG-001: in-session password change (phase 1).
 * Reached from Settings; requires authenticated session.
 */
@Serializable
data object PasswordChangeRoute

/**
 * UPG-001: password change confirm (phase 2) — sessionless deep-link target
 * from `/auth/password-change/confirm`. Token arrives via custom scheme
 * `foldio://auth/password-change/confirm?token=...` or Universal Link
 * `https://foldio.app/auth/password-change/confirm?token=...`.
 */
@Serializable
data class PasswordChangeConfirmRoute(val token: String? = null)

/**
 * UPG-001: email verification screen shown after register (PENDING_VERIFICATION).
 * Also re-entered from a deep link `foldio://auth/verify?token=...` /
 * `https://foldio.app/auth/verify?token=...`.
 */
@Serializable
data class EmailVerifyRoute(val email: String? = null, val token: String? = null)

/**
 * UPG-001: cold-start biometric unlock gate when biometric enrolment is enabled.
 * Routed from the root session gate when isHydrated && hasEnroledBiometric.
 */
@Serializable
data object BiometricUnlockRoute

// Home screen routes

/**
 * Home dashboard route (W4.5). Bottom-nav start destination after login.
 * Surfaces aggregate storage, quick actions, sync state, and a Recents strip.
 */
@Serializable
data object HomeRoute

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

/**
 * PR #63 fix-loop-2 — Sync activity tab. Placeholder landing surface for the
 * 5-tab bottom-bar / nav-rail (Home / Files / Recents / Sync / Settings).
 * The full Sync feature (conflict queue, retry controls, peer-device list)
 * ships as a follow-up.
 */
@Serializable
data object SyncRoute

@Serializable
data object SettingsRoute

@Serializable
data object SearchRoute

// UPG-014: MovePickerRoute + BatchMovePickerRoute removed. The Move picker
// is no longer a NavGraph destination — it's an in-screen dialog rendered
// from FileBrowserScreen, driven by `showMovePickerFor` /
// `showBatchMovePickerForIds` on FileBrowserState. See
// `docs/improvements/UPG-014-move-picker-as-dialog.md`.
