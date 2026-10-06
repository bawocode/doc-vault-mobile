package app.docvault.platform

import androidx.compose.runtime.Composable

// iOS push needs APNs (Apple Developer Program, OQ-16): nothing to ask for until then.
@Composable
actual fun rememberNotificationPermission(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }
