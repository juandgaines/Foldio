package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.withContext
import platform.UIKit.UIApplication

/** Reads [UIApplication.protectedDataAvailable], which UIKit only allows on the main thread. */
internal class IosProtectedDataAvailability(
    private val dispatchers: DispatcherProvider,
) : ProtectedDataAvailability {

    override suspend fun isAvailable(): Boolean = withContext(dispatchers.main) {
        UIApplication.sharedApplication.protectedDataAvailable
    }
}
