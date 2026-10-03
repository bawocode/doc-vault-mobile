package app.docvault.ui

import androidx.compose.ui.window.ComposeUIViewController
import app.docvault.di.initKoin

fun MainViewController() = ComposeUIViewController { App() }

/** iOS simulator reaches the host's localhost directly. Release URL is set at Stage 12. */
fun initKoinIos(isDebug: Boolean) {
    initKoin(apiBaseUrl = if (isDebug) "http://localhost:3000" else "https://api.docvault.invalid", isDebug = isDebug)
}
