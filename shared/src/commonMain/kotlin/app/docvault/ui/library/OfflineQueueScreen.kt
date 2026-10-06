package app.docvault.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.LibraryController
import app.docvault.data.documents.LibraryStore
import app.docvault.data.documents.PendingUpload
import app.docvault.data.documents.UploadProgress
import app.docvault.data.documents.UploadState
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class QueueItem(val upload: PendingUpload, val progress: UploadProgress?)

data class QueueState(
    val items: List<QueueItem> = emptyList(),
    val categories: List<CategoryDto> = emptyList(),
    val online: Boolean = true,
    val uploadOnMobileData: Boolean = true,
    val backgroundUploads: Boolean = true,
)

/** Waiting to upload (SCR-p42): queued files, their offline edits, and the mobile-data rule. */
class OfflineQueueViewModel(private val controller: LibraryController, store: LibraryStore) : ViewModel() {
    val state: StateFlow<QueueState> = combine(
        store.uploads(), controller.uploads.progress, store.categories(), controller.network.status, controller.settings.uploadOnMobileData,
    ) { uploads, progress, categories, network, mobileData ->
        QueueState(
            items = uploads.filter { it.state != UploadState.Failed }.map { QueueItem(it, progress[it.documentId]) },
            categories = categories,
            online = network.online,
            uploadOnMobileData = mobileData,
            backgroundUploads = controller.backgroundUploads,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), QueueState(backgroundUploads = controller.backgroundUploads))

    fun rename(id: String, title: String) = viewModelScope.launch { if (title.isNotBlank()) controller.rename(id, title) }
    fun setCategories(id: String, ids: List<String>) = viewModelScope.launch { controller.setCategories(id, ids) }
    fun remove(id: String) = viewModelScope.launch { controller.uploads.cancel(id) }
    fun setUploadOnMobileData(on: Boolean) = viewModelScope.launch { controller.settings.setUploadOnMobileData(on) }
}

@Composable
fun OfflineQueueScreen(vm: OfflineQueueViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    OfflineQueueContent(state, onBack, vm::rename, vm::setCategories, vm::remove, vm::setUploadOnMobileData)
}

@Composable
fun OfflineQueueContent(
    state: QueueState,
    onBack: () -> Unit,
    onRename: (String, String) -> Unit,
    onCategories: (String, List<String>) -> Unit,
    onRemove: (String) -> Unit,
    onMobileData: (Boolean) -> Unit,
) {
    val c = DocVaultTheme.colors
    var renaming by remember { mutableStateOf<PendingUpload?>(null) }
    var categorising by remember { mutableStateOf<PendingUpload?>(null) }
    val total = state.items.sumOf { it.upload.sizeBytes }
    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Row(Modifier.fillMaxWidth().padding(start = DvSpace.s1, top = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(DvIcons.Back, contentDescription = "Back", tint = c.textPrimary) }
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = DvSpace.pageInset, end = DvSpace.pageInset, bottom = DvSpace.s5),
            verticalArrangement = Arrangement.spacedBy(DvSpace.s3),
        ) {
            item {
                Text(QueueCopy.TITLE, style = DocVaultTheme.type.display, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                Text(QueueCopy.count(state.items.size, LibraryCopy.size(total)), style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1))
                Text(
                    QueueCopy.explain(state.online, state.uploadOnMobileData, state.backgroundUploads),
                    style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(top = DvSpace.s3),
                )
            }
            if (state.items.isEmpty()) item { Text(QueueCopy.EMPTY, style = DocVaultTheme.type.body, color = c.textSecondary) }
            items(state.items, key = { it.upload.documentId }) { item ->
                QueueCard(item, state.categories, onRename = { renaming = item.upload }, onCategory = { categorising = item.upload }, onRemove = { onRemove(item.upload.documentId) })
            }
        }
        MobileDataRow(state.uploadOnMobileData, onMobileData)
    }
    renaming?.let { u ->
        var text by remember(u.documentId) { mutableStateOf(u.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename") },
            text = { TextField(value = text, onValueChange = { if (it.length <= 200) text = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onRename(u.documentId, text); renaming = null }, enabled = text.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    categorising?.let { u ->
        MoveToCategorySheet(u.title, u.categoryIds.toSet(), state.categories, onSave = { onCategories(u.documentId, it); categorising = null }, onDismiss = { categorising = null })
    }
}

@Composable
private fun QueueCard(item: QueueItem, categories: List<CategoryDto>, onRename: () -> Unit, onCategory: () -> Unit, onRemove: () -> Unit) {
    val c = DocVaultTheme.colors
    val u = item.upload
    val sent = item.progress?.bytesSent ?: minOf(u.partsDone.size * (u.partSize ?: 0L), u.sizeBytes)
    val pct = if (u.sizeBytes > 0) (sent * 100 / u.sizeBytes).toInt() else 0
    val names = u.categoryIds.mapNotNull { id -> categories.firstOrNull { it.id == id }?.name }
    Column(
        Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.lg)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.lg)).padding(DvSpace.s4),
        verticalArrangement = Arrangement.spacedBy(DvSpace.s2),
    ) {
        Text(u.title, style = DocVaultTheme.type.cardTitle, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(LibraryCopy.kindName(u.fileType), LibraryCopy.size(u.sizeBytes), u.pageCount?.let { if (it == 1) "1 page" else "$it pages" }).joinToString(" · "),
            style = DocVaultTheme.type.meta, color = c.textSecondary,
        )
        Text(QueueCopy.status(u.state, item.progress, pct), style = DocVaultTheme.type.label, color = c.textBody)
        Text(
            if (names.isEmpty()) "Category: Choose or let DocVault suggest" else "Category: ${names.joinToString(", ")} · ${QueueCopy.APPLIED_ON_UPLOAD}",
            style = DocVaultTheme.type.bodySmall, color = c.textBody,
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Button, onClickLabel = "Choose category", onClick = onCategory).padding(vertical = DvSpace.s2),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
            TextButton(onClick = onRename) { Text("Rename", style = DocVaultTheme.type.label, color = c.brandPrimary) }
            TextButton(onClick = onRemove) { Text("Remove from queue", style = DocVaultTheme.type.label, color = c.statusError) }
        }
    }
}

@Composable
private fun MobileDataRow(on: Boolean, onChange: (Boolean) -> Unit) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.bgSurface)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange) // one control: label + state
            .padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(QueueCopy.MOBILE_DATA, style = DocVaultTheme.type.body, color = c.textPrimary)
            Text(if (on) QueueCopy.MOBILE_DATA_ON else QueueCopy.MOBILE_DATA_OFF, style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
        Switch(checked = on, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = c.brandPrimary, uncheckedThumbColor = c.textSecondary, uncheckedTrackColor = c.bgSubtle, uncheckedBorderColor = c.textSecondary))
    }
}

object QueueCopy {
    const val TITLE = "Waiting to upload"
    const val EMPTY = "Nothing is waiting. New files upload as soon as you add them."
    const val APPLIED_ON_UPLOAD = "chosen while offline, applied on upload"
    const val MOBILE_DATA = "Upload on mobile data"
    const val MOBILE_DATA_ON = "On · uploads use Wi-Fi or mobile data"
    const val MOBILE_DATA_OFF = "Off · uploads wait for Wi-Fi"
    fun count(n: Int, size: String) = "${if (n == 1) "1 document" else "$n documents"} · $size"
    fun explain(online: Boolean, mobileData: Boolean, background: Boolean): String {
        val lead = when {
            !online -> "No connection."
            !mobileData -> "Waiting for Wi-Fi."
            else -> "Uploading now."
        }
        val tail = if (background) "These will upload on their own, even if you close the app. Nothing here is lost."
        else "These will upload while DocVault is open. Nothing here is lost."
        return "$lead $tail"
    }
    fun status(state: UploadState, p: UploadProgress?, pct: Int) = when {
        state == UploadState.Paused -> "Paused at $pct %"
        p?.waitingForWifi == true -> "Waiting for Wi-Fi" + if (pct > 0) " · $pct % sent" else ""
        p?.waitingForNetwork == true || p == null -> if (pct > 0) "Waiting · $pct % sent" else "Waiting"
        else -> "Uploading $pct %"
    }
}
