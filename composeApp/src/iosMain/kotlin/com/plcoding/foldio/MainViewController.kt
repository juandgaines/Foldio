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
            // TODO: wire an xcconfig / CI secret pipeline so prod iOS builds ship
            // with a populated `FoldioApiKey` plist entry.
            apiKey = (NSBundle.mainBundle.objectForInfoDictionaryKey("FoldioApiKey") as? String).orEmpty(),
        )
    }
) {
    App()
}
