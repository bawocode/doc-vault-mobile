package app.docvault.platform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.platform.LocalContext
import app.docvault.data.documents.PickedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * Android drag and drop from other apps: the read grant lasts only while we hold the drop's
 * permissions, so the files are copied at once (as for Share to DocVault) and the grant released.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun Modifier.fileDropTarget(onHover: (Boolean) -> Unit, onFiles: (List<PickedFile>) -> Unit): Modifier {
    val context = LocalContext.current
    val activity = context.activity() ?: return this
    val scope = rememberCoroutineScope()
    val hover by rememberUpdatedState(onHover)
    val files by rememberUpdatedState(onFiles)
    val target = remember(activity) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                hover(false)
                val drag = event.toAndroidDragEvent()
                val clip = drag.clipData ?: return false
                val uris = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
                if (uris.isEmpty()) return false
                val permissions = activity.requestDragAndDropPermissions(drag)
                scope.launch {
                    val copied = try {
                        withContext(Dispatchers.IO) { importShared(activity.applicationContext, uris) }
                    } finally {
                        permissions?.release()
                    }
                    if (copied.isNotEmpty()) files(copied)
                }
                return true
            }
            override fun onEntered(event: DragAndDropEvent) = hover(true)
            override fun onExited(event: DragAndDropEvent) = hover(false)
            override fun onEnded(event: DragAndDropEvent) = hover(false)
        }
    }
    return dragAndDropTarget(
        shouldStartDragAndDrop = { e ->
            val d = e.toAndroidDragEvent().clipDescription
            d != null && (0 until d.mimeTypeCount).any { i -> d.getMimeType(i).let { it.startsWith("application/") || it.startsWith("image/") } }
        },
        target = target,
    )
}

