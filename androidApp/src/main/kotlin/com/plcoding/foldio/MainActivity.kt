package com.plcoding.foldio

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.fragment.app.FragmentActivity
import com.plcoding.foldio.auth.platform.AuthDeepLinkRouter
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.auth.platform.DeepLinkHandler
import com.plcoding.foldio.externaledit.domain.ActivitySaveAsBridge
import org.koin.android.ext.android.inject

class MainActivity : FragmentActivity() {

    private val deepLinkRouter: AuthDeepLinkRouter by inject()
    private val biometricActivityHolder: BiometricActivityHolder by inject()
    private val saveAsBridge: ActivitySaveAsBridge by inject()

    // SAF `CreateDocument(mimeType)` contract is constructed at registration
    // time, but our save-as flow needs a per-call mime — keep a mutable field
    // and use the wildcard `CreateDocument("*/*")` contract; the launcher
    // call still passes the displayName so the picker pre-fills the right
    // suggested name. The provider/grant only cares about the destination
    // URI, not the contract's pre-bound mime.
    private lateinit var saveAsLauncher: ActivityResultLauncher<String>

    /**
     * Captured for unbind: the bridge holds it by identity so a recreate
     * cleanly hands off to the new instance's bound lambda.
     */
    private val saveAsBinding: (String, String) -> Unit = { displayName, _ ->
        saveAsLauncher.launch(displayName)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // U6 (#229): install the cold-start splash before super.onCreate so the
        // system swaps Theme.Foldio.Splash → postSplashScreenTheme (Theme.Foldio)
        // once the first frame is ready.
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Registered BEFORE `setContent` so it lands during the Activity's
        // CREATED state (AndroidX requirement). The contract is fixed to
        // `*/*` because the per-file mime travels via the
        // `SaveAsPicker.requestSave` lambda and the SAF picker derives the
        // suggested file type from the displayName extension regardless.
        saveAsLauncher = registerForActivityResult(
            ActivityResultContracts.CreateDocument("*/*"),
        ) { uri: Uri? ->
            saveAsBridge.deliverResult(uri)
        }
        saveAsBridge.bindLauncher(saveAsBinding)

        // Only route the launch intent on a FRESH create. On a config-change
        // recreation (e.g. rotation) the Activity keeps the original VIEW intent,
        // and re-routing it would re-fire the deep link (re-opening the confirm /
        // verify screen). Live links while running are handled by onNewIntent.
        if (savedInstanceState == null) {
            routeDeepLink(intent)
        }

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

    override fun onDestroy() {
        // Bridge holds the binding by identity; a recreated MainActivity will
        // overwrite the launcher via its own bind() before this fires for the
        // old instance.
        saveAsBridge.unbindLauncher(saveAsBinding)
        super.onDestroy()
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
