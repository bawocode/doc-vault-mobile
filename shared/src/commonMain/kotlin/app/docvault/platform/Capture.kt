package app.docvault.platform

import androidx.compose.runtime.Composable
import app.docvault.data.documents.PickedFile

/**
 * Photos → PDF (Stage 9, SCR-p18): the chosen photos become one PDF, a page per photo, in app storage.
 * Returns null where the platform can't offer it yet.
 */
@Composable
expect fun rememberPhotoPicker(onPicked: (List<PickedFile>) -> Unit): (() -> Unit)?

/**
 * Camera scan (ML Kit document scanner on Android, VisionKit on iOS): edge detection, crop and
 * clean-up happen on the phone; the result is a PDF. Returns null when the phone can't scan.
 */
@Composable
expect fun rememberDocumentScanner(onScanned: (List<PickedFile>) -> Unit): (() -> Unit)?
