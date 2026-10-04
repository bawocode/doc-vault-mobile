package app.docvault.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace

/** A selectable chip (category, tag): inverted when selected (DS-3). */
@Composable
internal fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = DocVaultTheme.colors
    Text(
        label,
        style = DocVaultTheme.type.bodySmall,
        color = if (selected) c.bgSurface else c.textPrimary,
        modifier = modifier.heightIn(min = DvSize.chip)
            .background(if (selected) c.textPrimary else c.bgSurface, RoundedCornerShape(DvRadius.pill))
            .border(1.dp, if (selected) c.textPrimary else c.borderDefault, RoundedCornerShape(DvRadius.pill))
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { this.selected = selected; stateDescription = if (selected) "Selected" else "Not selected" }
            .padding(horizontal = DvSpace.s3, vertical = DvSpace.s2),
    )
}

/**
 * Categorise sheet (SCR-p21, CAT-7): "File this under Finance?". Accept = the suggested category and
 * every suggested tag; Change = what's selected here; Skip = never asked again. Nothing is filed
 * without the user.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CategoriseSheet(
    doc: DocumentDto,
    categories: List<CategoryDto>,
    onAccept: () -> Unit,
    onChange: (categoryIds: List<String>, keepTagIds: List<String>) -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = DocVaultTheme.colors
    val suggestedId = doc.suggestion?.categoryId
    val suggestedTags = doc.tags.filter { it.source == "ai" && !it.confirmed }
    var chosen by remember { mutableStateOf(listOfNotNull(suggestedId).toSet() + doc.categoryIds) }
    var keep by remember { mutableStateOf(suggestedTags.map { it.id }.toSet()) }
    val untouched = chosen == (listOfNotNull(suggestedId).toSet() + doc.categoryIds) && keep == suggestedTags.map { it.id }.toSet()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.bgSurface) {
        Column(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6), verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
            Text(
                doc.suggestion?.categoryName?.let { "File this under $it?" } ?: "Keep these tags?",
                style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() },
            )
            Text(
                "Suggested from the document's contents. Nothing is filed until you confirm, and you can change it any time.",
                style = DocVaultTheme.type.bodySmall, color = c.textBody,
            )
            Text("Category", style = DocVaultTheme.type.label, color = c.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                categories.filter { it.parentId == null || it.id in chosen }.forEach { cat ->
                    ChoiceChip(
                        if (cat.id == suggestedId) "${cat.name} · suggested" else cat.name,
                        cat.id in chosen,
                        { chosen = if (cat.id in chosen) chosen - cat.id else chosen + cat.id },
                    )
                }
            }
            if (suggestedTags.isNotEmpty()) {
                Text("Tags · suggested, tap to keep", style = DocVaultTheme.type.label, color = c.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                    suggestedTags.forEach { t -> ChoiceChip(t.name, t.id in keep, { keep = if (t.id in keep) keep - t.id else keep + t.id }) }
                }
            }
            val acceptLabel = buildString {
                append("Accept")
                doc.suggestion?.categoryName?.let { append(" ").append(it) }
                if (suggestedTags.isNotEmpty()) append(if (doc.suggestion?.categoryName != null) " + " else " ").append(LibraryCopy.tagCount(suggestedTags.size))
            }
            if (untouched) DvButton(acceptLabel, onAccept) else DvButton("Save changes", { onChange(chosen.toList(), keep.toList()) })
            DvButton("Skip for now", onSkip, variant = ButtonVariant.Tertiary)
            Text("Your choices are kept if the document is ever re-read.", style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
    }
}

/** Move picker (SCR-p36): pick one or more categories; the accessible alternative to dragging. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveToCategorySheet(
    title: String,
    initial: Set<String>,
    categories: List<CategoryDto>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = DocVaultTheme.colors
    var chosen by remember { mutableStateOf(initial) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.bgSurface) {
        Column(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6)) {
            Text("Move \"$title\" to…", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            Text(
                "Pick one or more. This is the accessible alternative to dragging a card onto a tile.",
                style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1, bottom = DvSpace.s3),
            )
            orderedTree(categories).forEach { (cat, depth) ->
                val selected = cat.id in chosen
                Row(
                    Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin)
                        .clickable(role = Role.Checkbox) { chosen = if (selected) chosen - cat.id else chosen + cat.id }
                        .semantics { this.selected = selected }
                        .padding(start = (depth * 24).dp, top = DvSpace.s2, bottom = DvSpace.s2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(cat.name, style = DocVaultTheme.type.body, color = c.textPrimary, modifier = Modifier.weight(1f))
                    if (cat.id in initial) Text("current", style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(end = DvSpace.s2))
                    if (selected) Icon(DvIcons.Check, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(DvSize.icon))
                }
            }
            DvButton(
                when (chosen.size) { 0 -> "Remove from all categories"; 1 -> "Save in 1 category"; else -> "Save in ${chosen.size} categories" },
                { onSave(chosen.toList()) },
                modifier = Modifier.padding(top = DvSpace.s4),
            )
            DvButton(LibraryCopy.CANCEL, onDismiss, variant = ButtonVariant.Tertiary)
        }
    }
}

/** Categories in display order with their depth: parents by sortOrder, each followed by its children. */
fun orderedTree(categories: List<CategoryDto>): List<Pair<CategoryDto, Int>> {
    val byParent = categories.groupBy { it.parentId }
    val known = categories.mapTo(HashSet()) { it.id }
    val roots = categories.filter { it.parentId == null || it.parentId !in known }.sortedWith(compareBy({ it.sortOrder }, { it.name }))
    return roots.flatMap { root ->
        listOf(root to 0) + (byParent[root.id] ?: emptyList()).sortedWith(compareBy({ it.sortOrder }, { it.name })).map { it to 1 }
    }
}
