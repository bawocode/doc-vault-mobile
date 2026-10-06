package app.docvault.platform

import androidx.compose.runtime.Composable

/** Shares a file the app made (a report PDF) through the system share sheet. */
@Composable
expect fun rememberShareFile(): (bytes: ByteArray, filename: String, mimeType: String) -> Unit
