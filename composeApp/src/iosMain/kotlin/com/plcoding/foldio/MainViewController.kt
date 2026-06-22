package com.plcoding.foldio

import androidx.compose.ui.window.ComposeUIViewController
import com.plcoding.foldio.core.di.initKoin
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import platform.Foundation.NSBundle

@OptIn(ExperimentalNativeApi::class)
fun MainViewController() = ComposeUIViewController(
    configure = {
        initKoin(
            isDebug = Platform.isDebugBinary,
            // feature/api-key-auth — read the backend `x-api-key` value from
            // Info.plist (`FoldioApiKey`). The iOS app build is expected to
            // inject this at packaging time from a CI secret / xcconfig (mirroring
            // the Android `local.properties` flow). Empty fallback keeps fresh
            // checkouts compiling; in that state the server's filter will
            // (correctly) return 401 until a real key is provisioned.
            // TODO(feature/api-key-auth): wire an xcconfig / CI secret pipeline
            // so prod iOS builds ship with a populated `FoldioApiKey` plist
            // entry. Today this returns "" outside a hand-provisioned build.
            apiKey = (NSBundle.mainBundle.objectForInfoDictionaryKey("FoldioApiKey") as? String).orEmpty(),
        )
    }
) {
    App()
}
