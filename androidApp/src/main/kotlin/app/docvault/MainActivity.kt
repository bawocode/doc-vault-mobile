package app.docvault

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import app.docvault.data.documents.IncomingShares
import app.docvault.data.notify.AppLinks
import app.docvault.platform.importShared
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        // A tapped notification carries its routing data as extras (FCM `data`, Stage 9).
        intent?.getStringExtra("documentId")?.let { AppLinks.openDocument(it) }
        if (intent?.getStringExtra("importReview") != null) AppLinks.openImportReview()
        handleShare(intent)
    }

    /** Share to DocVault: copy the shared files now (the read grant ends with the share), then queue them. */
    private fun handleShare(intent: Intent?) {
        val uris = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }
        if (uris.isEmpty()) return
        lifecycleScope.launch {
            val files = withContext(Dispatchers.IO) { importShared(applicationContext, uris) }
            IncomingShares.offer(files)
        }
    }
}
