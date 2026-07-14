package com.plcoding.foldio.upload.data

import com.plcoding.foldio.auth.data.token.TokenRefresher
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.data.network.ApiKeyProvider
import com.plcoding.foldio.core.data.network.DeviceIdProvider
import com.plcoding.foldio.core.data.network.constructRoute
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue

/**
 * TODAY's [ChunkRequestFactory] (PR4b — extracted from PR4a's inline builder). The chunk `PUT` hits
 * our authenticated backend, so it stamps the SAME headers Ktor attaches on every in-process call:
 * `Authorization: Bearer <token>` ([SessionManager] — the identical source Ktor's `loadTokens` reads,
 * NO duplicated token logic), `x-api-key` / `X-Device-Id` / `X-App-Platform` (mirroring
 * `HttpClientFactory.defaultRequest`), `Content-Type: application/octet-stream`, and
 * `X-Chunk-Checksum: sha256:<hex>` (`docs/backend-api/04-upload-flow.md`).
 *
 * Token freshness (§2.5): foreground-enqueued chunks send immediately with a live token; a background
 * 401 is NOT refreshed in the delegate window — the engine defers to the next foreground resume scan,
 * which calls [refreshCredentials] then re-enqueues.
 */
@OptIn(ExperimentalForeignApi::class)
internal class AuthedChunkRequestFactory(
    private val sessionManager: SessionManager,
    private val apiKeyProvider: ApiKeyProvider,
    private val deviceIdProvider: DeviceIdProvider,
    private val tokenRefresher: TokenRefresher,
    private val logger: FoldioLogger,
) : ChunkRequestFactory {

    override suspend fun requestFor(uploadId: String, chunkIndex: Int, checksumHex: String): NSURLRequest? {
        val token = sessionManager.getAccessToken()
        if (token.isNullOrBlank()) {
            logger.warn(tag = TAG, message = "no access token — deferring chunk $chunkIndex")
            return null
        }
        val url = NSURL.URLWithString(constructRoute("/uploads/$uploadId/chunks/$chunkIndex")) ?: return null
        return NSMutableURLRequest(uRL = url).apply {
            setHTTPMethod("PUT")
            setValue("Bearer $token", forHTTPHeaderField = "Authorization")
            setValue(apiKeyProvider.apiKey(), forHTTPHeaderField = "x-api-key")
            setValue(deviceIdProvider.deviceId(), forHTTPHeaderField = "X-Device-Id")
            setValue(deviceIdProvider.platform.wireValue, forHTTPHeaderField = "X-App-Platform")
            setValue("application/octet-stream", forHTTPHeaderField = "Content-Type")
            setValue("sha256:$checksumHex", forHTTPHeaderField = "X-Chunk-Checksum")
        }
    }

    override suspend fun refreshCredentials() {
        try {
            // Pass the current token as the "failed" token so TokenRefresher does a real network
            // refresh (current == failed ⇒ not the already-rotated short-circuit); SessionManager then
            // holds the fresh bearer requestFor reads.
            tokenRefresher.tryRefresh(failedAccessToken = sessionManager.getAccessToken())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "foreground token refresh failed — will retry next scan", throwable = e)
        }
    }

    private companion object {
        const val TAG = "AuthedChunkRequest"
    }
}
