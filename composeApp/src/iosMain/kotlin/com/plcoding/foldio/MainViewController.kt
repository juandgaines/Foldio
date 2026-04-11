package com.plcoding.foldio

import androidx.compose.ui.window.ComposeUIViewController
import com.plcoding.foldio.core.di.initKoin
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform

@OptIn(ExperimentalNativeApi::class)
fun MainViewController() = ComposeUIViewController(
    configure = {
        initKoin(
            isDebug = Platform.isDebugBinary,
        )
    }
) {
    App()
}
