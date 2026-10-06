package app.docvault

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.docvault.ui.App

// FragmentActivity (a ComponentActivity) so BiometricPrompt can attach for the app lock (AUTH-9).
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate: shows the launch theme's splash until the first frame (Theme.DocVault.Starting).
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }
}
