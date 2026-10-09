package app.docvault.platform

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

@Composable
actual fun rememberShareFile(): (ByteArray, String, String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { bytes, filename, mime ->
            // Cache only: the share folder is replaced on every share, nothing accumulates.
            val dir = File(context.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
            val file = File(dir, filename.replace('/', '_'))
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

@Composable
actual fun rememberOpenFile(): (ByteArray, String, String) -> Unit {
    val context = LocalContext.current
    val share = rememberShareFile()
    return remember(context) {
        { bytes, filename, mime ->
            val dir = File(context.cacheDir, "open").apply { deleteRecursively(); mkdirs() }
            val file = File(dir, filename.replace('/', '_'))
            file.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(view)
            } catch (e: android.content.ActivityNotFoundException) {
                share(bytes, filename, mime) // no app opens it: let the user pick one
            }
        }
    }
}
