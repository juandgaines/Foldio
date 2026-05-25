package com.plcoding.foldio.core.data.network

/**
 * Stable per-install device identifier + platform label for backend log
 * correlation during multi-device testing.
 *
 * - [deviceId] is a UUID generated once on first launch and persisted in
 *   plain platform key-value storage (Android `SharedPreferences`, iOS
 *   `NSUserDefaults`). It is NOT secret material — the server treats it
 *   as an opaque debug label, never as an auth identifier. An app
 *   uninstall resetting it is acceptable.
 * - [platform] is a constant per build target: [DevicePlatform.ANDROID] on
 *   Android, [DevicePlatform.IOS] on iOS. Its [DevicePlatform.wireValue] is
 *   what goes on the wire in the `X-App-Platform` header.
 *
 * Both values are surfaced to the backend on every HTTP request via the
 * `X-Device-Id` + `X-App-Platform` headers, set by [createHttpClient]'s
 * `defaultRequest` block. The backend uses them to disambiguate which
 * physical device of a given user initiated an action and which devices
 * received each SSE broadcast — see backend spec 017 for the full
 * contract.
 *
 * Synchronous reads keep the HTTP plumbing simple: the `defaultRequest`
 * block is not a suspend context, so a suspending API would require
 * pre-warming. Platform actuals back the value with the OS's
 * synchronous KV stores; first-call generation + persistence completes
 * in microseconds.
 */
interface DeviceIdProvider {

    val platform: DevicePlatform

    fun deviceId(): String
}

/**
 * Build-target platform label sent to the backend in the `X-App-Platform`
 * header. An enum (rather than a raw string) keeps the set of valid values
 * closed and the wire encoding in one place — see [wireValue].
 */
enum class DevicePlatform(val wireValue: String) {
    ANDROID("android"),
    IOS("ios"),
}
