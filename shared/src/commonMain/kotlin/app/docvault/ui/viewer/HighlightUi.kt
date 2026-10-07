package app.docvault.ui.viewer

import app.docvault.ui.components.DvSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.docvault.data.highlights.HighlightColor
import app.docvault.data.highlights.HighlightDto
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace

/**
 * Highlight inks, drawn with Multiply over the white page so the text stays crisp under them. Pages
 * are always white, so these don't change with the theme.
 */
fun HighlightColor.fill(): Color = when (this) {
    HighlightColor.Yellow -> Color(0xFFFFE066)
    HighlightColor.Green -> Color(0xFFA8E6A1)
    HighlightColor.Blue -> Color(0xFFA7D3F5)
    HighlightColor.Pink -> Color(0xFFF7B2C8)
    HighlightColor.Purple -> Color(0xFFCDB8F2)
}

/** Five colour dots; each is a labelled button ("Yellow highlight"). */
@Composable
private fun ColorRow(selected: HighlightColor?, onPick: (HighlightColor) -> Unit) {
    val c = DocVaultTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(DvSpace.s1), verticalAlignment = Alignment.CenterVertically) {
        HighlightColor.entries.forEach { color ->
            val on = color == selected
            Box(
                Modifier.size(DvSize.touchMin)
                    .clickable(role = Role.Button, onClickLabel = "Highlight") { onPick(color) }
                    .semantics {
                        contentDescription = "${color.label} highlight"
                        this.selected = on
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(28.dp).background(color.fill(), CircleShape)
                        .border(if (on) 3.dp else 1.dp, if (on) c.textPrimary else c.borderDefault, CircleShape),
                )
            }
        }
    }
}

/** Shown while text is selected: pick a colour to highlight, add a note, copy, or cancel. */
@Composable
fun SelectionBar(
    lastColor: HighlightColor,
    onColor: (HighlightColor) -> Unit,
    onNote: () -> Unit,
    onCopy: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = DocVaultTheme.colors
    Column(
        modifier.fillMaxWidth().background(c.bgSurface)
            .border(1.dp, c.borderDefault)
            .padding(horizontal = DvSpace.s3, vertical = DvSpace.s2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Highlight", style = DocVaultTheme.type.label, color = c.textSecondary, modifier = Modifier.weight(1f))
            IconButton(onClick = onCancel) { Icon(DvIcons.Close, contentDescription = "Cancel selection", tint = c.textSecondary) }
        }
        ColorRow(selected = lastColor, onPick = onColor)
        Row(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
            TextButton(onClick = onNote) { Text("Add note", style = DocVaultTheme.type.label, color = c.brandPrimary) }
            TextButton(onClick = onCopy) { Text("Copy", style = DocVaultTheme.type.label, color = c.brandPrimary) }
        }
    }
}

/** Add or edit a note; the highlighted text is its title. */
@Composable
fun NoteDialog(title: String, initial: String?, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val c = DocVaultTheme.colors
    var text by remember { mutableStateOf(initial.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgSurface,
        title = {
            Text(
                "“$title”", style = DocVaultTheme.type.section, color = c.textPrimary, maxLines = 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { contentDescription = "Note title: $title" },
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 5000) text = it },
                label = { Text("Note") },
                placeholder = { Text("Why this matters, what to do…") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        dismissButton = { DvButton("Cancel", onDismiss, variant = ButtonVariant.Secondary, fullWidth = false) },
        confirmButton = { DvButton("Save note", { onSave(text) }, fullWidth = false) },
    )
}

/** A highlight's title, page, note, colour and actions (in a sheet on phones, in the side panel on large screens). */
@Composable
fun HighlightDetail(
    h: HighlightDto,
    onColor: (HighlightColor) -> Unit,
    onEditNote: () -> Unit,
    onDelete: () -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = DvSpace.pageInset,
) {
    val c = DocVaultTheme.colors
    run {
        Column(Modifier.padding(horizontal = horizontalPadding).padding(bottom = DvSpace.s6)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 4.dp).width(4.dp).heightIn(min = 40.dp).background(HighlightColor.of(h.color).fill(), RoundedCornerShape(2.dp)))
                Column(Modifier.padding(start = DvSpace.s3)) {
                    Text(h.text, style = DocVaultTheme.type.section, color = c.textPrimary, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                    Text("Page ${h.page}", style = DocVaultTheme.type.meta, color = c.textSecondary)
                }
            }
            h.note?.let {
                Text(it, style = DocVaultTheme.type.body, color = c.textBody, modifier = Modifier.padding(top = DvSpace.s3))
            }
            Text("Colour", style = DocVaultTheme.type.label, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s4))
            ColorRow(selected = HighlightColor.of(h.color), onPick = onColor)
            Spacer(Modifier.size(DvSpace.s3))
            DvButton(if (h.note == null) "Add note" else "Edit note", onEditNote, variant = ButtonVariant.Secondary)
            Spacer(Modifier.size(DvSpace.s2))
            DvButton("Remove highlight", onDelete, variant = ButtonVariant.Tertiary)
        }
    }
}

/** Tapping a highlight on a phone: its details in a sheet. */
@Composable
fun HighlightSheet(h: HighlightDto, onColor: (HighlightColor) -> Unit, onEditNote: () -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    DvSheet(onDismiss) { HighlightDetail(h, onColor, onEditNote, onDelete) }
}

/** Every highlight and note in the document, in reading order; tap one to go to its page. */
@Composable
fun HighlightsList(items: List<HighlightDto>, onOpen: (HighlightDto) -> Unit, selectedId: String? = null, inset: androidx.compose.ui.unit.Dp = DvSpace.pageInset, modifier: Modifier = Modifier) {
    val c = DocVaultTheme.colors
    Column(modifier) {
        Column(Modifier.padding(horizontal = inset)) {
            val notes = items.count { it.note != null }
            Text(
                if (items.isEmpty()) "Press and hold on text to highlight it. Add a note to remember why."
                else "${items.size} highlight${if (items.size == 1) "" else "s"} · $notes note${if (notes == 1) "" else "s"}",
                style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1, bottom = DvSpace.s3),
            )
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(DvSpace.s1)) {
            items(items, key = { it.id }) { h ->
                val on = h.id == selectedId
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (on) c.brandTint else Color.Transparent)
                        .clickable(role = Role.Button, onClickLabel = "Go to page ${h.page}") { onOpen(h) }
                        .semantics { selected = on }
                        .padding(horizontal = inset, vertical = DvSpace.s2),
                ) {
                    Box(Modifier.padding(top = 3.dp).width(4.dp).heightIn(min = 36.dp).background(HighlightColor.of(h.color).fill(), RoundedCornerShape(2.dp)))
                    Column(Modifier.padding(start = DvSpace.s3).weight(1f)) {
                        Text(h.text, style = DocVaultTheme.type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = c.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        h.note?.let { Text(it, style = DocVaultTheme.type.bodySmall, color = c.textBody, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
                        Text("Page ${h.page}", style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
            item { Spacer(Modifier.size(DvSpace.s6)) }
        }
    }
}

/** The list in a sheet (phones). */
@Composable
fun HighlightsListSheet(items: List<HighlightDto>, onOpen: (HighlightDto) -> Unit, onDismiss: () -> Unit) {
    DvSheet(onDismiss) {
        Text(
            "Highlights & notes", style = DocVaultTheme.type.title1, color = DocVaultTheme.colors.textPrimary,
            modifier = Modifier.padding(horizontal = DvSpace.pageInset).semantics { heading() },
        )
        HighlightsList(items, onOpen, modifier = Modifier.heightIn(max = 560.dp))
    }
}
