package app.docvault.platform

import androidx.compose.runtime.Composable

/** iOS folder watching (security-scoped bookmarks from the Files picker) isn't built yet. */
@Composable
actual fun rememberFolderPicker(onPicked: (WatchedFolder?) -> Unit): (() -> Unit)? = null

/** iOS has no device-wide file access; folders from Files will come with folder watching. */
@Composable
actual fun rememberWholePhoneAccess(): WholePhoneAccess = WholePhoneAccess(granted = false, request = null)
