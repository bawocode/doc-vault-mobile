package app.docvault.ui.ask

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.docvault.data.ask.AnswerPart
import app.docvault.data.ask.AnswerState
import app.docvault.data.ask.AnswerStatus
import app.docvault.data.ask.Citation
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.viewer.ViewerTarget

/**
 * Chip labels in answer order: the first chip for a document names it ("1 · Home Insurance Policy ·
 * p.3"), later ones only the page ("2 · p.7"); a deleted source reads "1 · source deleted".
 */
fun chipLabels(parts: List<AnswerPart>, citations: Map<Int, Citation>): Map<Int, String> {
    val named = mutableSetOf<String>()
    val out = linkedMapOf<Int, String>()
    for (p in parts) {
        if (p !is AnswerPart.Chip || p.index in out) continue
        val c = citations[p.index]
        out[p.index] = when {
            c == null || c.deleted -> "${p.index} · ${AskCopy.SOURCE_DELETED}"
            named.add(c.documentId) -> listOfNotNull("${p.index}", c.documentTitle, c.page?.let { "p.$it" }).joinToString(" · ")
            else -> listOfNotNull("${p.index}", c.page?.let { "p.$it" }).joinToString(" · ")
        }
    }
    return out
}

fun Citation.viewerTarget(): ViewerTarget? =
    if (deleted || page == null) null else ViewerTarget(documentId, page, range, ViewerTarget.Origin.Ask, headingPath.lastOrNull())

/** The answer text with tappable citation chips inline, and gap lines in amber below. */
@Composable
fun AnswerBody(answer: AnswerState, onOpen: (ViewerTarget) -> Unit) {
    val c = DocVaultTheme.colors
    val labels = chipLabels(answer.parts, answer.citations)
    val textParts = answer.parts.filter { it !is AnswerPart.Gap }
    if (textParts.isNotEmpty()) {
        val text = buildAnnotatedString {
            for (p in textParts) {
                when (p) {
                    is AnswerPart.Text -> append(p.text)
                    is AnswerPart.Chip -> {
                        val cite = answer.citations[p.index]
                        // Non-breaking spaces: a chip wraps as one unit, never mid-label.
                        val label = "\u00A0${labels[p.index]?.replace(' ', '\u00A0')}\u00A0"
                        val target = cite?.viewerTarget()
                        append(' ')
                        if (target != null) {
                            withLink(
                                LinkAnnotation.Clickable(
                                    tag = "cite-${p.index}",
                                    styles = TextLinkStyles(SpanStyle(background = c.brandTint, color = c.brandPressed, fontWeight = FontWeight.SemiBold)),
                                ) { onOpen(target) },
                            ) { append(label) }
                        } else {
                            withStyle(SpanStyle(background = c.bgSubtle, color = c.textSecondary)) { append(label) }
                        }
                    }
                    is AnswerPart.Gap -> Unit
                }
            }
        }
        Text(text, style = DocVaultTheme.type.body, color = c.textPrimary)
    }
    answer.parts.filterIsInstance<AnswerPart.Gap>().forEach { gap ->
        Text(
            AskCopy.GAP_PREFIX + gap.text,
            style = DocVaultTheme.type.bodySmall,
            color = c.warningTint.content,
            modifier = Modifier.fillMaxWidth().padding(top = DvSpace.s2)
                .background(c.warningTint.background, RoundedCornerShape(DvRadius.md)).padding(DvSpace.s3),
        )
    }
}

/** One answer with its states (SCR-p29–31). */
@Composable
fun AnswerBlock(
    answer: AnswerState,
    scopeName: String,
    isLast: Boolean,
    connectionLost: Boolean,
    feedback: String?,
    onOpen: (ViewerTarget) -> Unit,
    onPassages: () -> Unit,
    onRetry: () -> Unit,
    onKeepPartial: () -> Unit,
    onSearchAll: (() -> Unit)?,
    onFeedback: (String) -> Unit,
    onGoDeeper: (() -> Unit)? = null,
) {
    val c = DocVaultTheme.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
        when (answer.status) {
            AnswerStatus.NotFound -> NotFoundCard(answer, scopeName, onSearchAll)
            else -> {
                if (answer.status == AnswerStatus.Streaming && !answer.hasText) {
                    Text(
                        if (answer.messageId == null) AskCopy.SEARCHING else AskCopy.answering(answer.passageCount),
                        style = DocVaultTheme.type.meta, color = c.textSecondary,
                    )
                }
                AnswerBody(answer, onOpen)
            }
        }
        if (answer.status == AnswerStatus.Complete && answer.basedOn != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    AskCopy.basedOn(answer.basedOn.passages, answer.basedOn.documents),
                    style = DocVaultTheme.type.label, color = c.brandPrimary,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onPassages).padding(vertical = DvSpace.s3),
                )
                FeedbackButton(DvIcons.ThumbUp, "Helpful", feedback == "up") { onFeedback("up") }
                FeedbackButton(DvIcons.ThumbDown, "Not helpful", feedback == "down") { onFeedback("down") }
            }
            // RES-1: a report that breaks the question into parts, from the same documents.
            if (onGoDeeper != null) DvButton(AskCopy.GO_DEEPER, onGoDeeper, variant = ButtonVariant.Secondary)
        }
        if (isLast && answer.status == AnswerStatus.Partial && connectionLost) {
            Notice(AskCopy.CONNECTION_LOST)
            // Stacked: each button is full width.
            DvButton(AskCopy.TRY_AGAIN, onRetry, variant = ButtonVariant.Primary)
            DvButton(AskCopy.KEEP_PARTIAL, onKeepPartial, variant = ButtonVariant.Secondary)
        }
        if (answer.status == AnswerStatus.Error) {
            Notice(answer.error?.message ?: AskCopy.ERROR)
            if (isLast && answer.error?.retryable != false) DvButton(AskCopy.TRY_AGAIN, onRetry, variant = ButtonVariant.Secondary)
        }
    }
}

@Composable
private fun FeedbackButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val c = DocVaultTheme.colors
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = if (selected) "$label, selected" else label }) {
        Icon(icon, contentDescription = null, tint = if (selected) c.brandPrimary else c.textSecondary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Notice(text: String) {
    val c = DocVaultTheme.colors
    Text(
        text, style = DocVaultTheme.type.bodySmall, color = c.warningTint.content,
        modifier = Modifier.fillMaxWidth().background(c.warningTint.background, RoundedCornerShape(DvRadius.md)).padding(DvSpace.s3),
    )
}

@Composable
private fun NotFoundCard(answer: AnswerState, scopeName: String, onSearchAll: (() -> Unit)?) {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.lg)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.lg)).padding(DvSpace.s4),
        verticalArrangement = Arrangement.spacedBy(DvSpace.s2),
    ) {
        Text(AskCopy.NOT_FOUND_TITLE, style = DocVaultTheme.type.cardTitle, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(AskCopy.notFoundBody(scopeName), style = DocVaultTheme.type.bodySmall, color = c.textBody)
        if (answer.checked.isNotEmpty()) {
            Text(AskCopy.checked(answer.checked.take(3).map { it.title }), style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
        onSearchAll?.let { DvButton(AskCopy.SEARCH_ALL, it, variant = ButtonVariant.Secondary) }
    }
}

/** "4 passages from 2 documents": exactly what the answer was written from (SCR-p30). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PassagesSheet(answer: AnswerState, documentTitles: Map<String, String>, onOpen: (ViewerTarget) -> Unit, onDismiss: () -> Unit) {
    val c = DocVaultTheme.colors
    val byDoc = answer.retrieved.groupBy { it.documentId }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.bgSurface) {
        LazyColumn(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6), verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
            item {
                Text(
                    AskCopy.basedOn(answer.retrieved.size, byDoc.size).removePrefix("Based on ").replaceFirstChar { it.uppercase() },
                    style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.semantics { heading() },
                )
                Text(AskCopy.PASSAGES_NOTE, style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1))
            }
            for ((docId, passages) in byDoc.entries.sortedByDescending { (_, ps) -> ps.count { it.cited } }) {
                val cited = passages.filter { it.cited }
                val title = answer.citations.values.firstOrNull { it.documentId == docId }?.documentTitle ?: documentTitles[docId] ?: "Document"
                item(key = docId) {
                    Text(title, style = DocVaultTheme.type.cardTitle, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s2))
                    val n = passages.size
                    Text(
                        (if (n == 1) "1 passage" else "$n passages") + if (cited.isEmpty()) " · not cited" else "",
                        style = DocVaultTheme.type.meta, color = c.textSecondary,
                    )
                }
                items(cited.mapNotNull { r -> answer.citations[r.n] }, key = { "$docId-${it.index}" }) { cite ->
                    PassageCard(cite, onOpen)
                }
            }
        }
    }
}

@Composable
private fun PassageCard(cite: Citation, onOpen: (ViewerTarget) -> Unit) {
    val c = DocVaultTheme.colors
    val target = cite.viewerTarget()
    Column(
        Modifier.fillMaxWidth().background(c.bgCanvas, RoundedCornerShape(DvRadius.md)).padding(DvSpace.s3),
        verticalArrangement = Arrangement.spacedBy(DvSpace.s1),
    ) {
        Text(
            listOfNotNull("${cite.index}", cite.page?.let { "Page $it" }, cite.headingPath.lastOrNull()).joinToString(" · "),
            style = DocVaultTheme.type.label, color = c.textSecondary,
        )
        Text(if (cite.deleted) AskCopy.SOURCE_DELETED else "“${cite.quote.orEmpty().trim()}”", style = DocVaultTheme.type.bodySmall, color = c.textBody)
        if (target != null) {
            Text(
                "Open page ${cite.page} →", style = DocVaultTheme.type.label, color = c.brandPrimary,
                modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { onOpen(target) }.padding(vertical = DvSpace.s2),
            )
        }
    }
}
