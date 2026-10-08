package app.docvault.platform

import androidx.compose.runtime.Composable

/** A folder the user chose for DocVault to look in for new documents (2026-10-07). */
data class WatchedFolder(val uri: String, val name: String)

/** A document found in a watched folder. `modifiedAt` is epoch millis (0 = unknown). */
data class DeviceFile(
    val uri: String,
    val name: String,
    val sizeBytes: Long?,
    val mimeType: String?,
    val modifiedAt: Long,
    val folder: String,
)

/**
 * The system folder picker, granting DocVault lasting read access to that folder and its subfolders.
 * Null where the platform doesn't offer it yet (iOS, for now).
 */
@Composable
expect fun rememberFolderPicker(onPicked: (WatchedFolder?) -> Unit): (() -> Unit)?

/** The whole phone's shared storage (Download, Documents, …) as one watched "folder". */
val WHOLE_PHONE = WatchedFolder("docvault:whole-phone", "Whole phone (Download, Documents and more)")

/**
 * Access to the whole phone's shared storage, needed to find documents in Downloads (the folder picker
 * can't open it). Android 11+: the "All files access" settings screen; Android 9-10: read access.
 * `request` is null where it isn't available (iOS); `granted` is re-checked when the app resumes.
 */
class WholePhoneAccess(val granted: Boolean, val request: (() -> Unit)?)

@Composable
expect fun rememberWholePhoneAccess(): WholePhoneAccess

/** Lists PDF and Word files in a watched folder (and its subfolders); reads metadata only. */
interface FolderScanner {
    suspend fun scan(folder: WatchedFolder): List<DeviceFile>
    /** False when the access grant is gone (the folder was deleted or access revoked in settings). */
    fun accessible(folder: WatchedFolder): Boolean
    fun release(folder: WatchedFolder)
}

/** Platforms without folder access yet. */
object NoFolderScanner : FolderScanner {
    override suspend fun scan(folder: WatchedFolder) = emptyList<DeviceFile>()
    override fun accessible(folder: WatchedFolder) = false
    override fun release(folder: WatchedFolder) = Unit
}

/** True for the file types DocVault reads (by type, or by extension when the provider doesn't say). */
fun isReadableDocument(name: String, mimeType: String?): Boolean =
    mimeType in PickableMimeTypes || name.endsWith(".pdf", ignoreCase = true) || name.endsWith(".docx", ignoreCase = true)
