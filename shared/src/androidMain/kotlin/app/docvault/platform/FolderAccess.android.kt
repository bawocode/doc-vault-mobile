package app.docvault.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Storage Access Framework folder picker (scoped storage, no broad storage permission): the grant is
 * persisted so DocVault can look in the folder again later, including from background checks.
 * Android doesn't allow picking the root of Downloads or of the whole storage (11+); subfolders work.
 */
@Composable
actual fun rememberFolderPicker(onPicked: (WatchedFolder?) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree == null) return@rememberLauncherForActivityResult onPicked(null)
        runCatching {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        onPicked(WatchedFolder(tree.toString(), folderName(context, tree)))
    }
    return { launcher.launch(null) }
}

private fun folderName(context: Context, tree: Uri): String {
    val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0)?.let { return it }
    }
    return DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':').substringAfterLast('/').ifEmpty { "Folder" }
}

class AndroidFolderScanner(private val context: Context) : FolderScanner {
    override suspend fun scan(folder: WatchedFolder): List<DeviceFile> = withContext(Dispatchers.IO) {
        val tree = Uri.parse(folder.uri)
        val out = mutableListOf<DeviceFile>()
        // Breadth-first over the folder tree, bounded so a huge folder can't stall a scan.
        val queue = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree) to 0))
        var visited = 0
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        while (queue.isNotEmpty() && visited < MAX_ENTRIES) {
            val (docId, depth) = queue.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            runCatching {
                context.contentResolver.query(children, cols, null, null, null)?.use { c ->
                    while (c.moveToNext() && visited < MAX_ENTRIES) {
                        visited++
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        if (name.startsWith(".")) continue // hidden files and folders
                        val mime = c.getString(2)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < MAX_DEPTH) queue.addLast(id to depth + 1)
                        } else if (isReadableDocument(name, mime)) {
                            out += DeviceFile(
                                uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(),
                                name = name,
                                sizeBytes = if (c.isNull(3)) null else c.getLong(3),
                                mimeType = mime,
                                modifiedAt = if (c.isNull(4)) 0L else c.getLong(4),
                                folder = folder.name,
                            )
                        }
                    }
                }
            }
        }
        out
    }

    override fun accessible(folder: WatchedFolder): Boolean =
        context.contentResolver.persistedUriPermissions.any { it.uri.toString() == folder.uri && it.isReadPermission }

    override fun release(folder: WatchedFolder) {
        runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(folder.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private companion object {
        const val MAX_DEPTH = 6
        const val MAX_ENTRIES = 5_000
    }
}
