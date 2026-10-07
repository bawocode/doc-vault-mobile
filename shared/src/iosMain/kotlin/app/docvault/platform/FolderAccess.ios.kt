package app.docvault.platform

import androidx.compose.runtime.Composable

/** iOS folder watching (security-scoped bookmarks from the Files picker) isn't built yet. */
@Composable
actual fun rememberFolderPicker(onPicked: (WatchedFolder?) -> Unit): (() -> Unit)? = null
