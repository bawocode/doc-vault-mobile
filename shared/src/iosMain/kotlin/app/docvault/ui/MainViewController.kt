package app.docvault.ui

import androidx.compose.ui.window.ComposeUIViewController
import app.docvault.di.AppConfig
import app.docvault.di.initKoin
import app.docvault.platform.iosPlatformModule

fun MainViewController() = ComposeUIViewController { App() }

/** iOS simulator reaches the host's localhost directly. Release URL is set at Stage 12. */
fun initKoinIos(isDebug: Boolean, appVersion: String) {
    val url = if (isDebug) "http://localhost:3000" else "https://api.docvault.invalid"
    initKoin(AppConfig(url, isDebug, appVersion), iosPlatformModule())
}
