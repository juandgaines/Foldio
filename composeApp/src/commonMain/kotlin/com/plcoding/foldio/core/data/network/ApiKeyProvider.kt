package com.plcoding.foldio.core.data.network

/**
 * Build-time API key that backs the `x-api-key` header on every request to the
 * Foldio backend (mirrors Tasky's `POST /apiKey` → `x-api-key` flow).
 *
 * Implementations are platform-specific so each entry point can source the key
 * from whatever build-time channel that platform exposes:
 *  - Android reads `BuildConfig.API_KEY`, which the `:androidApp` Gradle script
 *    extracts from `local.properties` and embeds as a generated string field —
 *    matching the convention used by the Tasky Android app.
 *  - iOS reads it from `Info.plist` (or an equivalent environment-injected
 *    source) at app launch.
 *
 * The shared HTTP client reads this on every outbound request via its
 * `defaultRequest` block. The value is treated as opaque — the client never
 * parses or normalises it.
 *
 * Synchronous read so the `defaultRequest` block (non-suspending in Ktor) can
 * call it without pre-warming.
 */
interface ApiKeyProvider {
    fun apiKey(): String
}

/**
 * Plain holder backed by a string provided once at process boot (resolved by
 * each platform's entry point and passed into `initKoin`). Decouples the
 * shared HTTP layer from how each platform sources the value.
 */
class StaticApiKeyProvider(private val apiKey: String) : ApiKeyProvider {
    override fun apiKey(): String = apiKey
}
