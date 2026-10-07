package app.docvault.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.docvault.data.documents.PickedFile

/** iPad drag and drop (UIDropInteraction) isn't built yet. */
@Composable
actual fun Modifier.fileDropTarget(onHover: (Boolean) -> Unit, onFiles: (List<PickedFile>) -> Unit): Modifier = this
