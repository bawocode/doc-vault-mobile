package app.docvault.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** iOS: ads, purchases and crash reports come later (the Firebase/AdMob iOS SDKs live in the Xcode project). */
@Composable
actual fun AdBanner(unitId: String, modifier: Modifier) = Unit

@Composable
actual fun rememberAdPrivacyOptions(): (() -> Unit)? = null
