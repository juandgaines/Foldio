package com.plcoding.foldio.auth.platform

import org.koin.mp.KoinPlatformTools

/**
 * Swift -> Kotlin entry point for auth deep links. Called from
 * `iosApp/iosApp/iOSApp.swift` inside `application(_:open:options:)` and
 * `application(_:continue:restorationHandler:)`.
 *
 * Returns `true` if the URL was a recognised auth deep link and was forwarded onto the
 * [AuthDeepLinkRouter]. Returns `false` for unrelated URLs so the host can decide
 * whether to surface "unsupported link" UI or hand the URL back to UIKit.
 */
fun handleAuthDeepLink(urlString: String): Boolean {
    val link = DeepLinkHandlerIOS.parse(urlString) ?: return false
    val router = KoinPlatformTools.defaultContext().getOrNull()?.get<AuthDeepLinkRouter>()
        ?: return false
    router.emit(link)
    return true
}
