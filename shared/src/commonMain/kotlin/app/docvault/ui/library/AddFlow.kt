package app.docvault.ui.library

import app.docvault.ui.components.DvSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.docvault.data.documents.CategoryDto
import app.docvault.platform.formatShortDate
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.theme.tabular

/** Add sheet (SCR-p18): Files, plus Photos and Scan where the phone offers them (null = hidden). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(onDismiss: () -> Unit, onChooseFiles: () -> Unit, onPhotos: (() -> Unit)? = null, onScan: (() -> Unit)? = null, onFindOnPhone: (() -> Unit)? = null, folderCount: Int = 0) {
    val c = DocVaultTheme.colors
    DvSheet(onDismiss) {
        Column(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6)) {
            Text(LibraryCopy.ADD, style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            Text(LibraryCopy.ADD_BODY, style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(top = DvSpace.s2))
            onFindOnPhone?.let { FindOnPhoneOption(folderCount, it) }
            AddOption(DvIcons.Folder, LibraryCopy.ADD_FILES, LibraryCopy.ADD_FILES_HINT, onChooseFiles)
            onPhotos?.let { AddOption(DvIcons.Photo, LibraryCopy.ADD_PHOTOS, LibraryCopy.ADD_PHOTOS_HINT, it) }
            onScan?.let { AddOption(DvIcons.Scan, LibraryCopy.ADD_SCAN, LibraryCopy.ADD_SCAN_HINT, it) }
            Text(LibraryCopy.ADD_SHARE_HINT, style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s4))
        }
    }
}

@Composable
private fun AddOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, hint: String, onClick: () -> Unit) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(top = DvSpace.s3)
            .border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md))
            .clickable(onClickLabel = title, role = Role.Button, onClick = onClick)
            .heightIn(min = DvSize.control).padding(DvSpace.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(c.brandTint, RoundedCornerShape(DvRadius.md)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(DvSize.icon))
        }
        Column(Modifier.padding(start = DvSpace.s3)) {
            Text(title, style = DocVaultTheme.type.section, color = c.textPrimary)
            Text(hint, style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
    }
}

/** Add-Picker (SCR-p19): picked files, duplicate notes, optional category, one confirm button. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddPickerScreen(
    state: AddPickerState,
    categories: List<CategoryDto>,
    onAddMore: () -> Unit,
    onRemove: (String) -> Unit,
    onCategory: (String?) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val c = DocVaultTheme.colors
    Column(Modifier.fillMaxSize().background(c.bgCanvas).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = DvSpace.s2, vertical = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(DvIcons.Close, contentDescription = LibraryCopy.CANCEL, tint = c.textPrimary) }
            Text(
                "Add ${LibraryCopy.count(state.items.size)}",
                style = DocVaultTheme.type.section,
                color = c.textPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            DvButton("Add more", onAddMore, variant = ButtonVariant.Tertiary, height = DvSize.controlSmall, fullWidth = false)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = DvSpace.pageInset, vertical = DvSpace.s2),
            verticalArrangement = Arrangement.spacedBy(DvSpace.s2),
        ) {
            items(state.items, key = { it.documentId }) { item -> PickRow(item, onRemove) }
            item {
                Text("Category", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s4))
                Text("Optional", style = DocVaultTheme.type.meta, color = c.textSecondary)
                FlowRow(Modifier.padding(top = DvSpace.s2), horizontalArrangement = Arrangement.spacedBy(DvSpace.s2), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                    Chip("Let DocVault suggest", state.categoryId == null) { onCategory(null) }
                    categories.forEach { cat -> Chip(cat.name, state.categoryId == cat.id) { onCategory(cat.id) } }
                }
                Text(
                    "A suggestion appears on each card once it's been read. You confirm or change it in one tap — nothing is filed without you.",
                    style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s2),
                )
                Text(LibraryCopy.PRIVACY, style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s4))
            }
        }
        Column(Modifier.fillMaxWidth().background(c.bgSurface).padding(DvSpace.pageInset)) {
            DvButton(confirmLabel(state), onConfirm, enabled = !state.staging && state.uploads + state.links > 0, loading = state.staging)
            if (state.uploads > 0) {
                Text(
                    "About ${LibraryCopy.size(state.totalBytes)} · Processing takes about a minute per file",
                    style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary,
                    modifier = Modifier.padding(top = DvSpace.s2).align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

internal fun confirmLabel(s: AddPickerState): String = when {
    s.staging -> "Checking files…"
    s.uploads > 0 && s.links > 0 -> "Upload ${s.uploads} and link ${s.links}"
    s.links > 0 -> "Link ${s.links}"
    else -> "Upload ${s.uploads}"
}

@Composable
private fun PickRow(item: PickItem, onRemove: (String) -> Unit) {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.md))
            .border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md)).padding(DvSpace.s3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                LibraryCopy.fileLabel(item.fileType ?: "other"),
                style = DocVaultTheme.type.label.copy(fontWeight = FontWeight.Bold),
                color = c.textOnBrand,
                modifier = Modifier.background(if (item.fileType == "docx") c.statusInfo else c.statusError, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp),
            )
            Column(Modifier.weight(1f).padding(start = DvSpace.s3)) {
                Text(item.file.name, style = DocVaultTheme.type.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = when {
                    item.fileType == null -> "Not a PDF or Word file — it won't be added"
                    item.failed -> "Couldn't open this file"
                    item.staged == null -> "Checking…"
                    else -> listOfNotNull(LibraryCopy.size(item.staged.sizeBytes), item.staged.pageCount?.let(LibraryCopy::pages)).joinToString(" · ")
                }
                Text(meta, style = DocVaultTheme.type.meta.tabular(), color = if (item.fileType == null || item.failed) c.statusError else c.textSecondary)
            }
            if (item.fileType != null && item.staged == null && !item.failed) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.brandPrimary)
            }
            IconButton(onClick = { onRemove(item.documentId) }) {
                Icon(DvIcons.Close, contentDescription = "Remove ${item.file.name}", tint = c.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
        item.duplicateOf?.let { existing ->
            Text(
                "Already in your library (added ${formatShortDate(existing.createdAt)}). We'll keep the existing card and add it to the category you choose, without uploading again.",
                style = DocVaultTheme.type.meta, color = c.infoTint.content,
                modifier = Modifier.padding(top = DvSpace.s2).fillMaxWidth().background(c.infoTint.background, RoundedCornerShape(DvRadius.sm)).padding(DvSpace.s2),
            )
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = DocVaultTheme.colors
    Text(
        label,
        style = DocVaultTheme.type.bodySmall,
        color = if (selected) c.bgSurface else c.textPrimary,
        modifier = Modifier.heightIn(min = DvSize.chip)
            .background(if (selected) c.textPrimary else c.bgSurface, RoundedCornerShape(DvRadius.pill))
            .border(1.dp, if (selected) c.textPrimary else c.borderDefault, RoundedCornerShape(DvRadius.pill))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = DvSpace.s3, vertical = DvSpace.s2),
    )
}
