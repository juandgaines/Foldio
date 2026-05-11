package com.plcoding.foldio

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.fragment.app.FragmentActivity
import com.plcoding.foldio.auth.platform.AuthDeepLinkRouter
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.auth.platform.DeepLinkHandler
import org.koin.android.ext.android.inject

class MainActivity : FragmentActivity() {

    private val deepLinkRouter: AuthDeepLinkRouter by inject()
    private val biometricActivityHolder: BiometricActivityHolder by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        routeDeepLink(intent)

        setContent {
            App()
        }
    }

    override fun onResume() {
        super.onResume()
        biometricActivityHolder.bind(this)
    }

    override fun onPause() {
        biometricActivityHolder.unbind(this)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        routeDeepLink(intent)
    }

    private fun routeDeepLink(intent: Intent?) {
        val link = DeepLinkHandler.parse(intent) ?: return
        deepLinkRouter.emit(link)
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
