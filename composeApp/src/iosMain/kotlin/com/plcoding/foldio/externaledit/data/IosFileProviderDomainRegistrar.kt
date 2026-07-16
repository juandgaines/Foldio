package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import platform.FileProvider.NSFileProviderDomain
import platform.FileProvider.NSFileProviderManager

/**
 * Registers the Foldio [NSFileProviderDomain] once at app start (ADR-030 Track B,
 * File Provider). The `FoldioFileProvider` extension serves items out of the App
 * Group `edit_exchange` dir; this just makes the domain exist so an editor can
 * open a staged file in-place and the system routes its save to `modifyItem`.
 *
 * Registered unconditionally (not auth-gated): the domain is empty until the user
 * actually edits a doc (which stages an item post-login via [IosEditExchangeStore]),
 * so registering while logged out is harmless.
 *
 * Bound `createdAtStart = true` in `PlatformModule.ios.kt` (mirrors
 * `DownloadRefreshReconciler`). If the App Group / extension isn't configured yet
 * (Phase B1 not done), `addDomain` fails and we log + ignore — the app keeps
 * running and `IosExternalEditor` falls back to the share-sheet hand-off.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosFileProviderDomainRegistrar(
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {
    init {
        applicationScope.launch(dispatchers.io) { register() }
    }

    private fun register() {
        val domain = NSFileProviderDomain(
            identifier = DOMAIN_ID,
            displayName = DOMAIN_DISPLAY_NAME,
        )
        // addDomain is idempotent-ish: re-adding an existing domain returns an
        // error we treat as benign. A missing-extension config also lands here.
        NSFileProviderManager.addDomain(domain) { error ->
            if (error != null) {
                logger.info(
                    tag = TAG,
                    message = "addDomain: ${error.localizedDescription} " +
                        "(benign if already added / extension not yet configured)",
                )
            } else {
                logger.info(tag = TAG, message = "File Provider domain registered")
            }
        }
    }

    companion object {
        /** Stable domain identifier; the extension resolves items within it. */
        const val DOMAIN_ID = "com.plcoding.foldio.editdomain"
        private const val DOMAIN_DISPLAY_NAME = "Foldio"
        private const val TAG = "FileProviderDomain"
    }
}
