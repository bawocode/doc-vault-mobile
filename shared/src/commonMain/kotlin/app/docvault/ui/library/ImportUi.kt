package app.docvault.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import app.docvault.data.device.DeviceImporter
import app.docvault.data.documents.PickedFile
import app.docvault.platform.DeviceFile
import app.docvault.platform.WatchedFolder
import app.docvault.platform.rememberFolderPicker
import app.docvault.ui.components.BannerTone
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvBanner
import app.docvault.ui.components.DvButton
import app.docvault.ui.components.DvSheet
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a scan of your folders found; null files = no scan result to show. */
data class ImportState(
    val scanning: Boolean = false,
    val found: List<DeviceFile>? = null,
    val unreachable: List<WatchedFolder> = emptyList(),
    /** Set when a scan found nothing new (a quiet message, not a sheet). */
    val nothingNew: Boolean = false,
)

/** Finding new documents in the folders you chose (Add, pull-to-refresh, the background notification). */
class ImportViewModel(private val importer: DeviceImporter) : ViewModel() {
    val folders: StateFlow<List<WatchedFolder>> = importer.folders().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val backgroundChecks: StateFlow<Boolean> = importer.backgroundChecks.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    private val _state = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = _state.asStateFlow()

    init {
        viewModelScope.launch { importer.ensureScheduled() }
    }

    /** [quiet]: pull-to-refresh — no "nothing new" message, and no-op without folders. */
    fun scan(quiet: Boolean = false) = viewModelScope.launch {
        if (!importer.hasFolders()) return@launch
        _state.update { it.copy(scanning = true, nothingNew = false) }
        val r = runCatching { importer.findNew() }.getOrNull()
        _state.value = when {
            r == null -> ImportState()
            r.newFiles.isEmpty() -> ImportState(unreachable = r.unreachable, nothingNew = !quiet)
            else -> ImportState(found = r.newFiles, unreachable = r.unreachable)
        }
    }

    fun addFolder(folder: WatchedFolder) = viewModelScope.launch {
        importer.addFolder(folder)
        scan()
    }

    fun removeFolder(folder: WatchedFolder) = viewModelScope.launch { importer.removeFolder(folder) }
    fun setBackgroundChecks(on: Boolean) = viewModelScope.launch { importer.setBackgroundChecks(on) }

    /** The ticked files go to the Add flow; unticked ones aren't offered again. */
    suspend fun accept(picked: List<DeviceFile>): List<PickedFile> {
        val offered = _state.value.found.orEmpty()
        _state.value = ImportState()
        return importer.accept(picked, offered)
    }

    /** "Not now": close, and offer the same files next time. */
    fun later() { _state.value = ImportState() }
    fun messageShown() = _state.update { it.copy(nothingNew = false) }

    suspend fun hasFolders() = importer.hasFolders()
}

/** "4 new documents found": tick the ones to add. */
@Composable
fun ImportReviewSheet(files: List<DeviceFile>, unreachable: List<WatchedFolder>, onAdd: (List<DeviceFile>) -> Unit, onLater: () -> Unit) {
    val c = DocVaultTheme.colors
    var picked by remember(files) { mutableStateOf(files.map { it.uri }.toSet()) }
    DvSheet(onLater) {
        Column(Modifier.padding(horizontal = DvSpace.pageInset)) {
            Text(
                if (files.size == 1) "1 new document found" else "${files.size} new documents found",
                style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() },
            )
            Text(
                "In the folders you chose. Nothing is uploaded until you add it; files you untick won't be offered again.",
                style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(top = DvSpace.s1),
            )
            if (unreachable.isNotEmpty()) {
                DvBanner(
                    "Can't open ${unreachable.joinToString { it.name }}",
                    "Access was removed or the folder moved. Choose it again in Profile › Folders DocVault checks.",
                    BannerTone.Warning, Modifier.padding(top = DvSpace.s3),
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
                Text("${picked.size} selected", style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.weight(1f))
                TextButton(onClick = { picked = if (picked.size == files.size) emptySet() else files.map { it.uri }.toSet() }) {
                    Text(if (picked.size == files.size) "Select none" else "Select all", style = DocVaultTheme.type.label, color = c.brandPrimary)
                }
            }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            items(files, key = { it.uri }) { f ->
                val on = f.uri in picked
                Row(
                    Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin)
                        .toggleable(on, role = Role.Checkbox) { picked = if (it) picked + f.uri else picked - f.uri }
                        .padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(on, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = c.brandPrimary))
                    Column(Modifier.weight(1f).padding(start = DvSpace.s2)) {
                        Text(f.name, style = DocVaultTheme.type.body, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(f.folder, f.sizeBytes?.let(LibraryCopy::size)).joinToString(" · "),
                            style = DocVaultTheme.type.meta, color = c.textSecondary,
                        )
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = DvSpace.pageInset).padding(top = DvSpace.s3, bottom = DvSpace.s6)) {
            DvButton(
                if (picked.size == 1) "Add 1 document" else "Add ${picked.size} documents",
                { onAdd(files.filter { it.uri in picked }) },
                enabled = picked.isNotEmpty(),
            )
            Spacer(Modifier.size(DvSpace.s2))
            DvButton("Not now", onLater, variant = ButtonVariant.Tertiary)
        }
    }
}

/** Profile › Folders DocVault checks: add or remove folders, background checks on or off. */
@Composable
fun WatchedFoldersScreen(vm: ImportViewModel, onBack: () -> Unit) {
    val c = DocVaultTheme.colors
    val folders by vm.folders.collectAsStateWithLifecycle()
    val background by vm.backgroundChecks.collectAsStateWithLifecycle()
    val pickFolder = rememberFolderPicker { f -> f?.let(vm::addFolder) }
    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = DvSpace.s1, vertical = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(DvIcons.Back, contentDescription = "Back", tint = c.textPrimary) }
            Text("Folders DocVault checks", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        }
        Column(Modifier.padding(horizontal = DvSpace.pageInset), verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
            Text(
                "DocVault looks in these folders (and their subfolders) for new PDF and Word files when you tap Add › Find new documents, when you pull down in the Library, and in the background. It only reads them; nothing is uploaded until you choose.",
                style = DocVaultTheme.type.bodySmall, color = c.textBody,
            )
            if (pickFolder == null) {
                DvBanner("Not available on this device yet", "Use Add › Choose from Files, or share files to DocVault.", BannerTone.Info)
            }
            folders.forEach { f ->
                Row(
                    Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.md)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md))
                        .padding(start = DvSpace.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(DvIcons.Folder, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(DvSize.icon))
                    Text(f.name, style = DocVaultTheme.type.body, color = c.textPrimary, modifier = Modifier.weight(1f).padding(start = DvSpace.s3))
                    IconButton(onClick = { vm.removeFolder(f) }) { Icon(DvIcons.Close, contentDescription = "Stop checking ${f.name}", tint = c.textSecondary) }
                }
            }
            pickFolder?.let { DvButton(if (folders.isEmpty()) "Choose a folder" else "Add another folder", it, variant = ButtonVariant.Secondary) }
            Text(
                "Android doesn't let apps watch the Downloads folder itself or the whole phone; choose a folder inside it (for example Download › Bills). For a one-off file, use Share › DocVault.",
                style = DocVaultTheme.type.meta, color = c.textSecondary,
            )
            Row(
                Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.md)).heightIn(min = DvSize.touchMin)
                    .toggleable(background, enabled = folders.isNotEmpty(), role = Role.Switch) { vm.setBackgroundChecks(it) }
                    .padding(horizontal = DvSpace.s4, vertical = DvSpace.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Check in the background", style = DocVaultTheme.type.body, color = c.textPrimary)
                    Text("About every 6 hours; a notification when new documents are there", style = DocVaultTheme.type.meta, color = c.textSecondary)
                }
                Switch(background, onCheckedChange = null, enabled = folders.isNotEmpty(), colors = SwitchDefaults.colors(checkedTrackColor = c.brandPrimary))
            }
        }
    }
}

/** Add sheet option: look in your folders now (or choose the first one). */
@Composable
fun FindOnPhoneOption(folderCount: Int, onClick: () -> Unit) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(top = DvSpace.s3)
            .background(c.brandTint, RoundedCornerShape(DvRadius.md))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = DvSize.control).padding(DvSpace.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(c.bgSurface, RoundedCornerShape(DvRadius.md)), contentAlignment = Alignment.Center) {
            Icon(DvIcons.Search, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(DvSize.icon))
        }
        Column(Modifier.padding(start = DvSpace.s3)) {
            Text("Find new documents on this phone", style = DocVaultTheme.type.section, color = c.textPrimary)
            Text(
                when (folderCount) {
                    0 -> "Choose a folder to check, like Documents or Download › Bills"
                    1 -> "Checks your chosen folder"
                    else -> "Checks your $folderCount chosen folders"
                },
                style = DocVaultTheme.type.meta, color = c.textSecondary,
            )
        }
    }
}
