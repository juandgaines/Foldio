package com.plcoding.foldio

import androidx.compose.ui.window.ComposeUIViewController
import com.plcoding.foldio.core.di.initKoin

fun MainViewController() = ComposeUIViewController(
    configure = {
        initKoin()
    }
) {
    App()
}
