package com.plcoding.foldio.auth.platform

import android.content.Intent
import android.net.Uri

/**
 * Parses an Android [Intent] for the auth deep-link surface (UPG-001 GAP-A).
 *
 * Two URI shapes are accepted (both registered in AndroidManifest.xml):
 *  - Custom scheme: `foldio://auth/{verify|password-change/confirm}?token=...`
 *  - App Link:      `https://foldio.app/auth/{verify|password-change/confirm}?token=...`
 *
 * Returns null when the intent is not a recognised auth deep link or when the
 * `token` query parameter is missing or blank — UPG-001-044 requires a graceful
 * error (not a crash) for malformed links; the caller renders an error state.
 */
object DeepLinkHandler {

    fun parse(intent: Intent?): AuthDeepLink? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val data = intent.data ?: return null
        return parse(data)
    }

    fun parse(uri: Uri): AuthDeepLink? {
        val scheme = uri.scheme ?: return null
        val host = uri.host ?: return null
        val path = uri.path.orEmpty()

        val isCustomScheme = scheme == "foldio" && host == "auth"
        val isAppLink = scheme == "https" && host == "foldio.app" && path.startsWith("/auth/")
        if (!isCustomScheme && !isAppLink) return null

        val token = uri.getQueryParameter("token")?.takeIf { it.isNotBlank() } ?: return null

        // For custom scheme, the leading segment after `auth` is in `path` (e.g. "/verify").
        // For App Link, the path includes the "/auth/" prefix.
        val routeSegment = when {
            isAppLink -> path.removePrefix("/auth/")
            else -> path.trimStart('/')
        }

        return when {
            routeSegment == "verify" -> AuthDeepLink.EmailVerify(token)
            routeSegment == "password-change/confirm" -> AuthDeepLink.PasswordChangeConfirm(token)
            else -> null
        }
    }
}
