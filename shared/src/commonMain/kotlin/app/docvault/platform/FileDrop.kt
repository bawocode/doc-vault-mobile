package app.docvault.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.docvault.data.documents.PickedFile

/**
 * Accepts files dragged in from another app (split screen / multi-window on tablets and foldables).
 * [onHover] drives the "Drop to add" overlay; [onFiles] gets readable copies of the dropped files.
 */
@Composable
expect fun Modifier.fileDropTarget(onHover: (Boolean) -> Unit, onFiles: (List<PickedFile>) -> Unit): Modifier
