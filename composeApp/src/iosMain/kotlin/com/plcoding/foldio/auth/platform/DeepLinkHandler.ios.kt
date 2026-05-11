package com.plcoding.foldio.auth.platform

import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents

/**
 * iOS deep-link parser. Mirrors `DeepLinkHandler.android.kt` semantics so the same
 * [AuthDeepLink] cases and acceptance behavior apply on both platforms.
 *
 * Two URI shapes are accepted:
 *  - Custom scheme: `foldio://auth/{verify|password-change/confirm}?token=...`
 *    (registered under `CFBundleURLTypes` in `iosApp/Info.plist`).
 *  - Universal Link: `https://foldio.app/auth/{verify|password-change/confirm}?token=...`
 *    (delivered via `NSUserActivity` from the Associated Domains entitlement).
 *
 * Returns null when the URL is not a recognised auth deep link or the `token` query
 * parameter is missing or blank.
 */
object DeepLinkHandlerIOS {

    fun parse(url: NSURL): AuthDeepLink? {
        val scheme = url.scheme ?: return null
        val host = url.host ?: return null
        val path = url.path.orEmpty()

        val isCustomScheme = scheme == "foldio" && host == "auth"
        val isUniversalLink = scheme == "https" && host == "foldio.app" && path.startsWith("/auth/")
        if (!isCustomScheme && !isUniversalLink) return null

        val token = readToken(url)?.takeIf { it.isNotBlank() } ?: return null

        val routeSegment = when {
            isUniversalLink -> path.removePrefix("/auth/")
            else -> path.trimStart('/')
        }

        return when (routeSegment) {
            "verify" -> AuthDeepLink.EmailVerify(token)
            "password-change/confirm" -> AuthDeepLink.PasswordChangeConfirm(token)
            else -> null
        }
    }

    fun parse(urlString: String): AuthDeepLink? {
        val url = NSURL.URLWithString(urlString) ?: return null
        return parse(url)
    }

    private fun readToken(url: NSURL): String? {
        val components = NSURLComponents.componentsWithURL(url, resolvingAgainstBaseURL = false)
            ?: return null
        val items = components.queryItems ?: return null
        for (item in items) {
            val nameValue = item as? platform.Foundation.NSURLQueryItem ?: continue
            if (nameValue.name == "token") return nameValue.value
        }
        return null
    }
}
