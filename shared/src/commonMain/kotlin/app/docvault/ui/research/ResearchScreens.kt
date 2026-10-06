package app.docvault.ui.research

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.ui.library.CardModel
import app.docvault.data.research.NoteDto
import app.docvault.data.research.ResearchDto
import app.docvault.data.research.toAnswer
import app.docvault.platform.formatShortDate
import app.docvault.platform.rememberShareFile
import app.docvault.ui.ask.AnswerBody
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.components.DvTextField
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.library.CardActions
import app.docvault.ui.library.DocumentCard
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.viewer.ViewerTarget

@Composable
private fun Page(onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = DocVaultTheme.colors
    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Row(Modifier.fillMaxWidth().padding(start = DvSpace.s1, top = DvSpace.s2)) {
            IconButton(onClick = onBack) { Icon(DvIcons.Back, contentDescription = "Back", tint = c.textPrimary) }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = DvSpace.pageInset, end = DvSpace.pageInset, bottom = DvSpace.s6),
            content = content,
        )
    }
}

private fun shortDate(iso: String) = runCatching { formatShortDate(iso) }.getOrDefault(iso.take(10))

// ---- One report (SCR-p32–34) -----------------------------------------------------------------

@Composable
fun ResearchScreen(vm: ResearchViewModel, onBack: () -> Unit, onOpen: (ViewerTarget) -> Unit, onQuickAnswer: (String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val share = rememberShareFile()
    LaunchedEffect(state.pdf) {
        val pdf = state.pdf ?: return@LaunchedEffect
        val title = state.research?.question?.replace(Regex("[^\\p{L}\\p{N} _-]+"), "")?.take(60)?.trim().orEmpty().ifEmpty { "Research report" }
        share(pdf, "$title.pdf", "application/pdf")
        vm.pdfShared()
    }
    ResearchContent(
        state, onBack, onOpen,
        onCancel = vm::cancel,
        onBackground = { vm.background(); onBack() },
        onRetry = vm::retry,
        onQuickAnswer = { state.research?.question?.let(onQuickAnswer) },
        onSaveNote = vm::saveNote,
        onSharePdf = vm::sharePdf,
    )
}

@Composable
fun ResearchContent(
    state: ResearchState,
    onBack: () -> Unit,
    onOpen: (ViewerTarget) -> Unit,
    onCancel: () -> Unit,
    onBackground: () -> Unit,
    onRetry: () -> Unit,
    onQuickAnswer: () -> Unit,
    onSaveNote: () -> Unit,
    onSharePdf: () -> Unit,
) {
    val c = DocVaultTheme.colors
    var confirmCancel by remember { mutableStateOf(false) }
    val r = state.research
    Page(onBack) {
        if (r == null) {
            Text(state.error ?: "Loading the report…", style = DocVaultTheme.type.body, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s4))
            return@Page
        }
        Text(r.question, style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(DvSpace.s2))
        when {
            r.active -> Progress(r, onBackground, onCancel = { confirmCancel = true })
            r.status == "failed" -> Failed(r, onRetry, onQuickAnswer)
            r.status == "cancelled" -> {
                Text("This report was cancelled. Nothing from it was kept.", style = DocVaultTheme.type.body, color = c.textBody, modifier = Modifier.padding(vertical = DvSpace.s4))
                DvButton("Quick answer instead", onQuickAnswer, variant = ButtonVariant.Secondary)
            }
            else -> Report(r, state.busy, onOpen, onSaveNote, onSharePdf)
        }
        state.error?.let { Text(it, style = DocVaultTheme.type.bodySmall, color = c.statusError, modifier = Modifier.padding(top = DvSpace.s3)) }
    }
    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text(ResearchCopy.CANCEL_TITLE) },
            text = { Text(ResearchCopy.CANCEL_BODY) },
            confirmButton = { TextButton(onClick = { confirmCancel = false; onCancel() }) { Text("Cancel report", color = c.statusError) } },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text("Keep going") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Progress(r: ResearchDto, onBackground: () -> Unit, onCancel: () -> Unit) {
    val c = DocVaultTheme.colors
    Text(
        listOfNotNull(ResearchCopy.step(r), ResearchCopy.eta(r.etaSeconds)).joinToString(" · "),
        style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(bottom = DvSpace.s4),
    )
    ResearchCopy.steps(r).forEach { (label, state) ->
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                when (state) {
                    ResearchCopy.DONE -> Icon(DvIcons.Check, contentDescription = "Done", tint = c.statusSuccess, modifier = Modifier.size(DvSize.icon))
                    ResearchCopy.RUNNING -> CircularProgressIndicator(Modifier.size(18.dp), color = c.brandPrimary, strokeWidth = 2.dp)
                    else -> Box(Modifier.size(10.dp).background(c.bgSubtle, CircleShape))
                }
            }
            Text(label, style = DocVaultTheme.type.body, color = if (state == ResearchCopy.WAITING) c.textSecondary else c.textPrimary, modifier = Modifier.padding(start = DvSpace.s3))
        }
    }
    if (r.subQuestions.isNotEmpty()) {
        Text("Looking into", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s5, bottom = DvSpace.s2))
        r.subQuestions.forEach { Text("• $it", style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(bottom = DvSpace.s1)) }
    }
    if (r.documentsUsed.isNotEmpty()) {
        Text("Using ${r.documentsUsed.size} ${if (r.documentsUsed.size == 1) "document" else "documents"}", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s4, bottom = DvSpace.s2))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
            r.documentsUsed.forEach { d ->
                Text(d.title, style = DocVaultTheme.type.label, color = c.brandPressed, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.background(c.brandTint, RoundedCornerShape(DvRadius.pill)).padding(horizontal = DvSpace.s3, vertical = DvSpace.s1))
            }
        }
    }
    Text(ResearchCopy.BACKGROUND, style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = DvSpace.s5))
    DvButton("Continue in background", onBackground, variant = ButtonVariant.Secondary)
    Spacer(Modifier.height(DvSpace.s2))
    DvButton("Cancel", onCancel, variant = ButtonVariant.Tertiary)
}

@Composable
private fun Failed(r: ResearchDto, onRetry: () -> Unit, onQuickAnswer: () -> Unit) {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(vertical = DvSpace.s4).background(c.warningTint.background, RoundedCornerShape(DvRadius.md)).padding(DvSpace.s4),
    ) {
        Text("The report stopped ${ResearchCopy.failedStep(r.step)}.", style = DocVaultTheme.type.section, color = c.warningTint.content)
        Text(
            if (r.sectionsDone > 0) "${r.sectionsDone} of ${r.subQuestions.size} sections are written and kept." else "The steps already finished are kept.",
            style = DocVaultTheme.type.bodySmall, color = c.warningTint.content, modifier = Modifier.padding(top = DvSpace.s1),
        )
    }
    DvButton(ResearchCopy.retryLabel(r.step), onRetry)
    Spacer(Modifier.height(DvSpace.s2))
    DvButton("Quick answer instead", onQuickAnswer, variant = ButtonVariant.Tertiary)
}

@Composable
private fun Report(r: ResearchDto, busy: Boolean, onOpen: (ViewerTarget) -> Unit, onSaveNote: () -> Unit, onSharePdf: () -> Unit) {
    val c = DocVaultTheme.colors
    val report = r.report ?: return
    Text(
        listOfNotNull(ResearchCopy.basedOn(report.sources.size), r.completedAt?.let(::shortDate)).joinToString(" · "),
        style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(bottom = DvSpace.s4),
    )
    Section("Overview") { if (report.overview.status == "complete") AnswerBody(report.overview.toAnswer(), onOpen) else NotFound() }
    report.sections.forEach { s ->
        Section(s.heading) { if (s.status == "complete") AnswerBody(s.toAnswer(), onOpen) else NotFound() }
    }
    Text("Sources", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s5, bottom = DvSpace.s2).semantics { heading() })
    report.sources.forEach { s ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin)
                .then(if (s.title != null) Modifier.clickable(role = Role.Button) { onOpen(ViewerTarget(s.documentId)) } else Modifier)
                .padding(vertical = DvSpace.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(DvIcons.Document, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(DvSize.icon))
            Text(s.title ?: "Deleted document", style = DocVaultTheme.type.body, color = if (s.title != null) c.textPrimary else c.textSecondary, modifier = Modifier.weight(1f).padding(start = DvSpace.s3))
            Text(ResearchCopy.passages(s.passages), style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
    }
    Spacer(Modifier.height(DvSpace.s5))
    DvButton(if (r.noteId != null) "Saved as a Research note" else "Save as Research note", onSaveNote, enabled = r.noteId == null && !busy)
    Spacer(Modifier.height(DvSpace.s2))
    DvButton("Share PDF", onSharePdf, variant = ButtonVariant.Secondary, loading = busy)
    Text(
        "The PDF lists the document and page for every statement. Your original files aren't attached.",
        style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s2),
    )
}

@Composable
private fun Section(heading: String, body: @Composable () -> Unit) {
    val c = DocVaultTheme.colors
    Text(heading, style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s4, bottom = DvSpace.s2).semantics { heading() })
    body()
}

@Composable
private fun NotFound() {
    Text(ResearchCopy.NOT_FOUND, style = DocVaultTheme.type.bodySmall, color = DocVaultTheme.colors.textSecondary)
}

// ---- Research notes (RES-5) ------------------------------------------------------------------

@Composable
fun NotesScreen(vm: NotesViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    NotesContent(state, onBack, onSearch = vm::search, onOpen = onOpen, onRemove = vm::remove)
}

@Composable
fun NotesContent(state: NotesState, onBack: () -> Unit, onSearch: (String) -> Unit, onOpen: (String) -> Unit, onRemove: (String) -> Unit) {
    val c = DocVaultTheme.colors
    var removing by remember { mutableStateOf<NoteDto?>(null) }
    Page(onBack) {
        Text("Research notes", style = DocVaultTheme.type.display, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text("Reports you saved. Each lists the documents it came from.", style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1, bottom = DvSpace.s4))
        DvTextField(label = "Search notes", value = state.query, onValueChange = onSearch)
        Spacer(Modifier.height(DvSpace.s4))
        val notes = state.notes
        when {
            notes == null -> Text(state.error ?: "Loading…", style = DocVaultTheme.type.body, color = c.textSecondary)
            notes.isEmpty() && state.query.isBlank() -> Text("No notes yet. Open a report and choose Save as Research note.", style = DocVaultTheme.type.body, color = c.textSecondary)
            notes.isEmpty() -> Text("No notes match “${state.query}”.", style = DocVaultTheme.type.body, color = c.textSecondary)
            else -> notes.forEach { n ->
                Column(
                    Modifier.fillMaxWidth().padding(bottom = DvSpace.s3)
                        .background(c.bgSurface, RoundedCornerShape(DvRadius.lg)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.lg))
                        .clickable(role = Role.Button) { onOpen(n.researchId) }.padding(DvSpace.s4),
                ) {
                    Text(n.title, style = DocVaultTheme.type.cardTitle, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf("Research note", shortDate(n.createdAt), if (n.sources.size == 1) "1 source" else "${n.sources.size} sources").joinToString(" · "),
                        style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1),
                    )
                    n.snippet?.let { Text(it, style = DocVaultTheme.type.bodySmall, color = c.textBody, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = DvSpace.s2)) }
                    if (n.sources.isNotEmpty())
                        Text(n.sources.joinToString(" · ") { it.title }, style = DocVaultTheme.type.label, color = c.brandPressed, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = DvSpace.s2))
                    TextButton(onClick = { removing = n }) { Text("Remove", style = DocVaultTheme.type.label, color = c.statusError) }
                }
            }
        }
    }
    removing?.let { n ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove this note?") },
            text = { Text("The note leaves your library. Your documents aren't affected.") },
            confirmButton = { TextButton(onClick = { removing = null; onRemove(n.id) }) { Text("Remove", color = c.statusError) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

// ---- Similar documents (SRCH-12) -------------------------------------------------------------

@Composable
fun SimilarScreen(vm: SimilarViewModel, title: String, cards: Map<String, CardModel>, onBack: () -> Unit, onOpen: (ViewerTarget) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    SimilarContent(state, title, cards, onBack, onOpen)
}

@Composable
fun SimilarContent(state: SimilarState, title: String, cards: Map<String, CardModel>, onBack: () -> Unit, onOpen: (ViewerTarget) -> Unit) {
    val c = DocVaultTheme.colors
    Page(onBack) {
        Text("Similar to “$title”", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(DvSpace.s4))
        val r = state.result
        when {
            r == null && state.error == null -> Text("Looking for similar documents…", style = DocVaultTheme.type.body, color = c.textSecondary)
            r == null -> Text(state.error!!, style = DocVaultTheme.type.body, color = c.textSecondary)
            r.status == "not_indexed" -> Text("This document is still being read. Try again in a minute.", style = DocVaultTheme.type.body, color = c.textSecondary)
            r.items.isEmpty() -> Text("Nothing in your library is close to this document.", style = DocVaultTheme.type.body, color = c.textSecondary)
            else -> r.items.forEach { item ->
                val card = cards[item.id]
                Box(Modifier.padding(bottom = DvSpace.s3)) {
                    if (card != null) DocumentCard(card, CardActions(onOpen = { onOpen(ViewerTarget(item.id)) }))
                    else Text(item.title, style = DocVaultTheme.type.cardTitle, color = c.textPrimary,
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(ViewerTarget(item.id)) }.padding(DvSpace.s4))
                }
            }
        }
    }
}

/** Library entry to saved reports (RES-5): shown once there is at least one note (online count). */
@Composable
fun NotesEntry(onOpen: () -> Unit) {
    val api = org.koin.compose.koinInject<app.docvault.data.research.ResearchApi>()
    var count by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { count = runCatching { api.notes().size }.getOrDefault(0) }
    if (count == 0) return
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2)
            .background(c.bgSurface, RoundedCornerShape(DvRadius.lg)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.lg))
            .clickable(role = Role.Button, onClick = onOpen).heightIn(min = DvSize.touchMin).padding(horizontal = DvSpace.s4, vertical = DvSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(DvIcons.Summary, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(DvSize.icon))
        Text("Research notes", style = DocVaultTheme.type.body, color = c.textPrimary, modifier = Modifier.weight(1f).padding(start = DvSpace.s3))
        Text(if (count == 1) "1 note" else "$count notes", style = DocVaultTheme.type.meta, color = c.textSecondary)
        Icon(DvIcons.Chevron, contentDescription = null, tint = c.textSecondary, modifier = Modifier.padding(start = DvSpace.s2).size(DvSize.icon))
    }
}
