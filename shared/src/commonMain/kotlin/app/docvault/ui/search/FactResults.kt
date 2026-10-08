package app.docvault.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.docvault.data.intelligence.FactHitDto
import app.docvault.data.intelligence.FactSearchResponseDto
import app.docvault.platform.Ymd
import app.docvault.platform.todayLocal
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.viewer.ViewerTarget
import app.docvault.ui.viewer.countdown
import app.docvault.ui.viewer.display

/** The best fact per document, documents in the server's order. */
internal fun bestPerDocument(items: List<FactHitDto>): List<FactHitDto> = items.distinctBy { it.documentId }

internal fun FactHitDto.target() = ViewerTarget(
    documentId = documentId,
    page = fact.page,
    range = if (fact.charEnd > fact.charStart) fact.charStart until fact.charEnd else null,
    origin = ViewerTarget.Origin.Search,
)

/**
 * "Find anything" (Document Intelligence P2), above the keyword results: what the query was understood
 * as; for a question, the answer from the documents' details with its passage ("Go to passage"), or
 * every matching document when several match (never one picked); otherwise the matching details.
 * Nothing found for a question offers Ask. Labelled as AI-extracted.
 */
@Composable
fun FactResults(
    facts: FactSearchResponseDto,
    readingQuestion: Boolean,
    onOpen: (ViewerTarget) -> Unit,
    onAsk: ((String) -> Unit)?,
    query: String,
) {
    val c = DocVaultTheme.colors
    val docs = bestPerDocument(facts.items)
    val answer = facts.plan.intent == "answer"
    var showAll by remember(facts) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
        if (facts.plan.understood.isNotEmpty()) {
            Text(
                "Understood: " + facts.plan.understood.joinToString(" · "),
                style = DocVaultTheme.type.meta, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (readingQuestion) Text("Reading your question…", style = DocVaultTheme.type.meta, color = c.brandPrimary)
        when {
            docs.isEmpty() && answer -> NoDetail(query, onAsk)
            docs.isEmpty() -> Unit
            answer && docs.size == 1 -> AnswerCard(docs.first(), onOpen)
            else -> {
                Text(
                    if (answer) "${docs.size} documents match" else "From your documents' details",
                    style = DocVaultTheme.type.label, color = c.textSecondary,
                    modifier = Modifier.semantics { heading() },
                )
                val shown = if (showAll) docs else docs.take(4)
                shown.forEach { DetailRow(it, onOpen) }
                if (docs.size > shown.size) {
                    TextButton(onClick = { showAll = true }) { Text("Show all ${docs.size}", style = DocVaultTheme.type.label, color = c.brandPrimary) }
                }
            }
        }
        if (docs.isNotEmpty()) {
            Text("Found in details AI extracted from your documents · check the passage", style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
    }
}

@Composable
private fun AnswerCard(hit: FactHitDto, onOpen: (ViewerTarget) -> Unit) {
    val c = DocVaultTheme.colors
    val f = hit.fact
    val date = f.valueDate?.let(Ymd::parse)
    Column(
        Modifier.fillMaxWidth().background(c.brandTint, RoundedCornerShape(DvRadius.md)).border(1.dp, c.brandTintBorder, RoundedCornerShape(DvRadius.md))
            .padding(DvSpace.s4),
        verticalArrangement = Arrangement.spacedBy(DvSpace.s1),
    ) {
        Text(f.label, style = DocVaultTheme.type.meta, color = c.textSecondary)
        Text(display(f), style = DocVaultTheme.type.title1, color = c.textPrimary)
        if (date != null) Text(countdown(todayLocal(), date), style = DocVaultTheme.type.body, color = c.brandPrimary)
        Text(hit.documentTitle, style = DocVaultTheme.type.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = c.textBody, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("“${f.quote}” · p.${f.page}", style = DocVaultTheme.type.meta, color = c.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
        TextButton(onClick = { onOpen(hit.target()) }, modifier = Modifier.heightIn(min = DvSize.touchMin)) {
            Text("Go to passage", style = DocVaultTheme.type.label, color = c.brandPrimary)
        }
    }
}

@Composable
private fun DetailRow(hit: FactHitDto, onOpen: (ViewerTarget) -> Unit) {
    val c = DocVaultTheme.colors
    val f = hit.fact
    val date = f.valueDate?.let(Ymd::parse)
    Row(
        Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.md)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md))
            .clickable(role = Role.Button, onClickLabel = "Go to passage on page ${f.page}") { onOpen(hit.target()) }
            .padding(horizontal = DvSpace.s4, vertical = DvSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(hit.documentTitle, style = DocVaultTheme.type.meta, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${f.label}: ${display(f)}" + (date?.let { " · ${countdown(todayLocal(), it)}" } ?: ""),
                style = DocVaultTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text("“${f.quote}”", style = DocVaultTheme.type.meta, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text("p.${f.page}", style = DocVaultTheme.type.label, color = c.brandPrimary, modifier = Modifier.padding(start = DvSpace.s2))
    }
}

@Composable
private fun NoDetail(query: String, onAsk: ((String) -> Unit)?) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.bgSubtle, RoundedCornerShape(DvRadius.md)).padding(start = DvSpace.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("No detail in your documents answers this.", style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.weight(1f).padding(vertical = DvSpace.s3))
        if (onAsk != null) TextButton(onClick = { onAsk(query.trim()) }) { Text("Ask instead", style = DocVaultTheme.type.label, color = c.brandPrimary) }
    }
}
