package app.docvault.ui.viewer

import app.docvault.ui.components.DvSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.KeyPointInput
import app.docvault.data.documents.UpdateDocumentRequest
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.components.DvTextField
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace

/**
 * Viewer summary sheet (SCR-p23): summary, key points (tap → that page), tags, all editable. Edits
 * are the user's from then on — re-reading the document never overwrites them (CARD-5).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SummarySheet(
    doc: DocumentDto,
    onOpenPage: (Int) -> Unit,
    onSave: (UpdateDocumentRequest) -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onDismiss: () -> Unit,
    onSimilar: (() -> Unit)? = null,
    /** Shown in the viewer's side panel (large screens) instead of a sheet. */
    inPanel: Boolean = false,
    /** A brief item's source passage: scroll there and highlight it. */
    onOpenPassage: (Passage) -> Unit = { onOpenPage(it.page) },
    /** Opens Details (everything extracted, with confirm/dismiss); null hides the link. */
    onDetails: (() -> Unit)? = null,
) {
    val c = DocVaultTheme.colors
    var editing by remember { mutableStateOf(false) }
    var title by remember(doc.id) { mutableStateOf(doc.title) }
    var summary by remember(doc.id) { mutableStateOf(doc.summary.orEmpty()) }
    var points by remember(doc.id) { mutableStateOf(doc.keyPoints.map { it.text }) }
    var newTag by remember { mutableStateOf("") }
    val fetched = rememberIntelligence(doc)
    var intel by remember(doc.id, fetched) { mutableStateOf(fetched) }
    val body = @Composable {
        Column(Modifier.padding(horizontal = if (inPanel) DvSpace.s4 else DvSpace.pageInset).padding(bottom = DvSpace.s6).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Summary", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.weight(1f).semantics { heading() })
                if (!editing) TextButton(onClick = { editing = true }) { Text("Edit", style = DocVaultTheme.type.section) }
            }
            if (editing) {
                DvTextField(label = "Title", value = title, onValueChange = { title = it.take(200) })
                DvTextField(label = "Summary", value = summary, onValueChange = { summary = it.take(400) })
                points.forEachIndexed { i, p ->
                    DvTextField(label = "Key point ${i + 1}", value = p, onValueChange = { v -> points = points.toMutableList().also { it[i] = v.take(200) } })
                }
                if (points.size < 5) TextButton(onClick = { points = points + "" }) { Text("Add key point", style = DocVaultTheme.type.label) }
                DvButton("Save", {
                    val kept = points.mapIndexedNotNull { i, t -> t.trim().takeIf { it.isNotEmpty() }?.let { KeyPointInput(it, doc.keyPoints.getOrNull(i)?.page) } }
                    onSave(
                        UpdateDocumentRequest(
                            title = title.trim().takeIf { it.isNotEmpty() && it != doc.title },
                            summary = summary.trim().takeIf { it != doc.summary.orEmpty() },
                            keyPoints = kept.takeIf { it.map { k -> k.text } != doc.keyPoints.map { k -> k.text } },
                        ),
                    )
                    editing = false
                })
                DvButton("Cancel", { editing = false; title = doc.title; summary = doc.summary.orEmpty(); points = doc.keyPoints.map { it.text } }, variant = ButtonVariant.Tertiary)
            } else {
                Text(
                    when {
                        doc.userEdited.summary || doc.userEdited.title || doc.userEdited.keyPoints -> "Edited by you"
                        doc.summaryStatus == "failed_retrying" -> "Summary unavailable right now — we'll retry in the background"
                        else -> "Generated from the document · you can edit any of it"
                    },
                    style = DocVaultTheme.type.meta, color = c.textSecondary,
                )
                doc.summary?.let { Text(it, style = DocVaultTheme.type.body, color = c.textBody) }
                if (doc.keyPoints.isNotEmpty()) {
                    Text("Key points", style = DocVaultTheme.type.label, color = c.textSecondary)
                    doc.keyPoints.forEach { k ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin)
                                .let { m -> k.page?.let { p -> m.clickable(onClickLabel = "Open page $p", role = Role.Button) { onOpenPage(p) } } ?: m }
                                .padding(vertical = DvSpace.s1),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(k.text, style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.weight(1f))
                            k.page?.let { Text("p.$it", style = DocVaultTheme.type.label, color = c.brandPrimary, modifier = Modifier.padding(start = DvSpace.s2)) }
                        }
                    }
                }
            }
            if (!editing) {
                BriefSection(doc, intel, onOpenPassage, onChanged = { intel = it }, onDetails = onDetails)
                DateRemindersSection(doc, showFoundDates = intel?.facts?.none { it.kind == "date_event" } ?: true)
            }
            Text("Tags", style = DocVaultTheme.type.label, color = c.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                doc.tags.forEach { t ->
                    Text(
                        if (t.confirmed) "${t.name}  ×" else "${t.name} · suggested  ×",
                        style = DocVaultTheme.type.bodySmall,
                        color = c.textPrimary,
                        modifier = Modifier.heightIn(min = DvSize.chip).background(c.bgSubtle, RoundedCornerShape(DvRadius.pill))
                            .clickable(role = Role.Button) { onRemoveTag(t.id) }
                            .semantics { contentDescription = "Remove tag ${t.name}" }
                            .padding(horizontal = DvSpace.s3, vertical = DvSpace.s2),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                DvTextField(label = "Add tag", value = newTag, onValueChange = { newTag = it.take(40) }, modifier = Modifier.weight(1f))
                DvButton("Add", { onAddTag(newTag.trim()); newTag = "" }, enabled = newTag.isNotBlank(), variant = ButtonVariant.Tertiary, fullWidth = false, modifier = Modifier.padding(start = 8.dp))
            }
            // SRCH-12 (OQ-20): a secondary action, as designed.
            if (onSimilar != null && !editing) {
                DvButton("Similar documents", onSimilar, variant = ButtonVariant.Secondary, modifier = Modifier.padding(top = 16.dp))
            }
        }
    }
    if (inPanel) body() else DvSheet(onDismiss) { body() }
}
