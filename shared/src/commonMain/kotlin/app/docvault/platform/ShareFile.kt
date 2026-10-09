package app.docvault.platform

import androidx.compose.runtime.Composable

/** Shares a file the app made (a report PDF) through the system share sheet. */
@Composable
expect fun rememberShareFile(): (bytes: ByteArray, filename: String, mimeType: String) -> Unit

/** Opens a file with the app that handles its type (an .ics in the calendar); the share sheet if none does. */
@Composable
expect fun rememberOpenFile(): (bytes: ByteArray, filename: String, mimeType: String) -> Unit
