package app.docvault.platform

import androidx.compose.runtime.Composable
import app.docvault.data.documents.PickedFile

/** MIME types the system picker offers (PDF and Word, BRIEF scope). */
val PickableMimeTypes = listOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
)

/** Returns a launcher for the system document picker (multi-select); empty list = cancelled. */
@Composable
expect fun rememberDocumentPicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit
