package app.docvault.platform

import androidx.compose.runtime.Composable
import app.docvault.data.documents.PickedFile

// PHPicker → PDF and VisionKit scanning need an iPhone to build and verify (no iOS simulator on this
// Mac): not offered on iOS yet, so the Add sheet hides both rows there.
@Composable
actual fun rememberPhotoPicker(onPicked: (List<PickedFile>) -> Unit): (() -> Unit)? = null

@Composable
actual fun rememberDocumentScanner(onScanned: (List<PickedFile>) -> Unit): (() -> Unit)? = null
