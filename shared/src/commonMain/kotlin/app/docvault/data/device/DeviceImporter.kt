package app.docvault.data.device

import app.docvault.data.documents.PickedFile
import app.docvault.data.offline.OfflineStore
import app.docvault.platform.DeviceFile
import app.docvault.platform.FolderScanner
import app.docvault.platform.WatchedFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class ScanResult(val newFiles: List<DeviceFile>, val unreachable: List<WatchedFolder>)

/**
 * Finds new documents in the folders you chose (2026-10-07): nothing is read until a scan, nothing is
 * uploaded until you pick it. A file offered once — added or left unticked — isn't offered again.
 */
class DeviceImporter(
    private val store: DeviceStore,
    private val scanner: FolderScanner,
    private val settings: OfflineStore,
    private val scheduler: DeviceScheduler,
    private val now: () -> Long,
) {
    fun folders(): Flow<List<WatchedFolder>> = store.folders()

    val backgroundChecks: Flow<Boolean> = settings.settingFlow(BACKGROUND).map { it != "off" }

    suspend fun addFolder(folder: WatchedFolder) {
        store.putFolder(folder, now())
        scheduler.scheduleFolderChecks(settings.setting(BACKGROUND) != "off")
    }

    suspend fun removeFolder(folder: WatchedFolder) {
        scanner.release(folder)
        store.deleteFolder(folder.uri)
        if (store.folderList().isEmpty()) scheduler.scheduleFolderChecks(false)
    }

    suspend fun setBackgroundChecks(on: Boolean) {
        settings.putSetting(BACKGROUND, if (on) "on" else "off")
        scheduler.scheduleFolderChecks(on && store.folderList().isNotEmpty())
    }

    /** Re-arms the background check (app start), in case the system dropped it. */
    suspend fun ensureScheduled() {
        scheduler.scheduleFolderChecks(settings.setting(BACKGROUND) != "off" && store.folderList().isNotEmpty())
    }

    /** Sign-out / delete-all: give back folder access, stop checks and reminders, forget everything. */
    suspend fun wipe(reminders: Reminders) {
        store.folderList().forEach(scanner::release)
        scheduler.scheduleFolderChecks(false)
        store.reminderList().forEach { reminders.delete(it) }
        store.clear()
    }

    suspend fun hasFolders() = store.folderList().isNotEmpty()

    suspend fun findNew(): ScanResult {
        val folders = store.folderList()
        val seen = store.seenUris()
        val unreachable = folders.filterNot(scanner::accessible)
        val files = folders.filter(scanner::accessible).flatMap { scanner.scan(it) }
        return ScanResult(newOnly(files, seen), unreachable)
    }

    /** The picked files go into the normal Add flow; the rest won't be offered again. */
    suspend fun accept(picked: List<DeviceFile>, offered: List<DeviceFile>): List<PickedFile> {
        val at = now()
        store.markSeen(picked.map { it.uri }, ADDED, at)
        store.markSeen(offered.filter { o -> picked.none { it.uri == o.uri } }.map { it.uri }, DISMISSED, at)
        return picked.map { PickedFile(it.uri, it.name, it.sizeBytes, it.mimeType) }
    }

    /** For the background check: the same new files notify only once. */
    suspend fun shouldNotify(newFiles: List<DeviceFile>): Boolean {
        if (newFiles.isEmpty()) return false
        val key = newFiles.map { it.uri }.sorted().hashCode().toString()
        if (settings.setting(LAST_NOTIFIED) == key) return false
        settings.putSetting(LAST_NOTIFIED, key)
        return true
    }

    companion object {
        const val ADDED = "added"
        const val DISMISSED = "dismissed"
        const val BACKGROUND = "import.background"
        const val LAST_NOTIFIED = "import.lastNotified"

        /** New = not offered before, one per file (the same file can sit in two watched folders), newest first. */
        fun newOnly(files: List<DeviceFile>, seen: Set<String>): List<DeviceFile> =
            files.filter { it.uri !in seen }.distinctBy { it.uri }.sortedByDescending { it.modifiedAt }
    }
}
