package app.docvault.platform

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import app.docvault.data.documents.PickedFile

@Composable
actual fun rememberDocumentPicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        val resolver = context.contentResolver
        onPicked(
            uris.map { uri ->
                var name = uri.lastPathSegment ?: "document"
                var size: Long? = null
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.let { name = it }
                        if (!c.isNull(1)) size = c.getLong(1)
                    }
                }
                PickedFile(uri.toString(), name, size, resolver.getType(uri))
            },
        )
    }
    return { launcher.launch(PickableMimeTypes.toTypedArray()) }
}
