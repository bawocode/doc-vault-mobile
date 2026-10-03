package app.docvault.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.LocalFiles
import app.docvault.data.documents.PendingUpload
import app.docvault.data.documents.PickedFile
import app.docvault.data.documents.StagedFile
import app.docvault.data.documents.UploadQueue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** One picked file in the Add-Picker (SCR-p19). */
data class PickItem(
    val documentId: String,
    val file: PickedFile,
    val fileType: String?, // null = not PDF/DOCX
    val staged: StagedFile? = null,
    val duplicateOf: DocumentDto? = null,
    val failed: Boolean = false,
) {
    val title: String get() = file.name.substringBeforeLast('.').ifBlank { file.name }
    val ready: Boolean get() = staged != null && fileType != null
}

data class AddPickerState(
    val items: List<PickItem> = emptyList(),
    val categoryId: String? = null, // null = "Let DocVault suggest"
) {
    val uploads get() = items.count { it.ready && it.duplicateOf == null }
    val links get() = items.count { it.ready && it.duplicateOf != null }
    val staging get() = items.any { it.fileType != null && it.staged == null && !it.failed }
    val totalBytes get() = items.filter { it.ready && it.duplicateOf == null }.sumOf { it.staged!!.sizeBytes }
}

/**
 * Picked files → staged copies (hashed, page-counted) → confirmed into the upload queue. A file whose
 * SHA-256 is already in the library is flagged before anything is sent: the server links it to the
 * chosen category instead of storing it twice (data-flows §1).
 */
class AddPickerViewModel(
    private val files: LocalFiles,
    private val store: LibraryStore,
    private val queue: UploadQueue,
) : ViewModel() {
    private val _state = MutableStateFlow(AddPickerState())
    val state: StateFlow<AddPickerState> = _state.asStateFlow()
    val categories: StateFlow<List<CategoryDto>> = store.categories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalUuidApi::class)
    fun add(picked: List<PickedFile>) {
        val items = picked.map { PickItem(Uuid.generateV7().toString(), it, fileTypeOf(it)) }
        _state.update { it.copy(items = it.items + items) }
        items.filter { it.fileType != null }.forEach { item ->
            viewModelScope.launch {
                val staged = runCatching { files.stage(item.file, item.documentId) }.getOrNull()
                val duplicate = staged?.let { store.findBySha(it.sha256) }
                replace(item.documentId) { it.copy(staged = staged, duplicateOf = duplicate, failed = staged == null) }
            }
        }
    }

    fun remove(documentId: String) {
        val item = _state.value.items.firstOrNull { it.documentId == documentId } ?: return
        _state.update { s -> s.copy(items = s.items.filterNot { it.documentId == documentId }) }
        item.staged?.let { viewModelScope.launch { files.delete(it.path) } }
    }

    fun chooseCategory(id: String?) = _state.update { it.copy(categoryId = id) }

    /** Queues every ready file; returns how many went in. Unsupported or failed files are dropped. */
    suspend fun confirm(): Int {
        val s = _state.value
        val now = Clock.System.now().toEpochMilliseconds()
        val ready = s.items.filter { it.ready }
        ready.forEachIndexed { i, item ->
            val staged = item.staged!!
            queue.enqueue(
                PendingUpload(
                    documentId = item.documentId,
                    stagedPath = staged.path,
                    thumbPath = staged.thumbPath,
                    filename = item.file.name,
                    title = item.title.take(200),
                    mimeType = item.file.mimeType ?: mimeOf(item.fileType!!),
                    fileType = item.fileType!!,
                    sizeBytes = staged.sizeBytes,
                    sha256 = staged.sha256,
                    pageCount = staged.pageCount,
                    categoryIds = listOfNotNull(s.categoryId),
                    createdAt = now + i, // keeps the picked order on the feed
                ),
            )
        }
        s.items.filterNot { it.ready }.forEach { it.staged?.let { st -> files.delete(st.path) } }
        _state.value = AddPickerState()
        return ready.size
    }

    fun cancel() {
        val items = _state.value.items
        _state.value = AddPickerState()
        viewModelScope.launch { items.forEach { it.staged?.let { st -> files.delete(st.path) } } }
    }

    private fun replace(id: String, f: (PickItem) -> PickItem) =
        _state.update { s -> s.copy(items = s.items.map { if (it.documentId == id) f(it) else it }) }

    companion object {
        fun fileTypeOf(file: PickedFile): String? {
            val name = file.name.lowercase()
            return when {
                file.mimeType == "application/pdf" || name.endsWith(".pdf") -> "pdf"
                file.mimeType == DOCX_MIME || name.endsWith(".docx") -> "docx"
                else -> null
            }
        }

        fun mimeOf(fileType: String) = if (fileType == "pdf") "application/pdf" else DOCX_MIME

        const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    }
}
