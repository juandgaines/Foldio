package com.plcoding.foldio.core.logging

import platform.Foundation.NSLog

/**
 * Device-console breadcrumb for the OUT-OF-PROCESS background-transfer path.
 *
 * Kermit's logs do NOT surface in `xcrun devicectl device console` / Console.app, so the
 * background-relaunch finalization path (which runs with no UI attached) was invisible on device.
 * `NSLog` DOES surface there. All calls are prefixed `[FoldioBG]` so the developer can filter with
 * `devicectl ... console | grep FoldioBG`. Debug-branch aid — cheap, no PII (file names only).
 */
internal fun bgLog(message: String) {
    // Compose the whole line in Kotlin and escape `%` so NSLog never treats it as a format string,
    // then call with NO vararg args. Passing a Kotlin String through NSLog's `%@` vararg slot
    // segfaults under Kotlin/Native (fragile ObjC object marshaling), so we avoid varargs entirely.
    NSLog("[FoldioBG] " + message.replace("%", "%%"))
}
