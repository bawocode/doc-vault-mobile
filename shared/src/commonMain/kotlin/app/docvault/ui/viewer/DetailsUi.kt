package app.docvault.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import app.docvault.data.documents.DocumentDto
import app.docvault.data.device.Reminders
import app.docvault.data.intelligence.CompareDto
import app.docvault.data.intelligence.EntityRefDto
import app.docvault.data.intelligence.FactDto
import app.docvault.platform.rememberShareFile
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import app.docvault.data.intelligence.IntelligenceApi
import app.docvault.data.intelligence.IntelligenceDto
import app.docvault.data.intelligence.UpdateFactRequest
import app.docvault.platform.Ymd
import app.docvault.platform.todayLocal
import app.docvault.ui.components.DvSheet
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** The Details tab's sections, in reading order: what to look at first, then reference material. */
internal data class DetailSection(val title: String, val facts: List<FactDto>)

internal fun detailSections(facts: List<FactDto>): List<DetailSection> {
    val live = facts.filter { it.status != "dismissed" }
    return listOf(
        "Items to review" to "review_item",
        "Your obligations" to "obligation",
        "Events and dates" to "date_event",
        "Money" to "amount",
        "People and organisations" to "party",
        "Places" to "place",
        "Reference numbers" to "identifier",
        "Terms" to "term",
    ).mapNotNull { (title, kind) ->
        val items = live.filter { it.kind == kind }
        val sorted = if (kind == "date_event") items.sortedBy { it.valueDate ?: "9999" } else items
        sorted.takeIf { it.isNotEmpty() }?.let { DetailSection(title, it) }
    }
}

/**
 * Details (Document Intelligence P3): everything extracted from the document, each with the passage
 * it came from — items to review ("Potentially important: …"), obligations, events, money, people and
 * organisations, places, reference numbers (copyable) and terms. Every item can be confirmed or
 * dismissed; dismissed items are listed at the end and can be restored. Never advice.
 */
@Composable
fun DetailsContent(
    doc: DocumentDto,
    onOpenPassage: (Passage) -> Unit,
    onCopy: (String) -> Unit,
    inPanel: Boolean = false,
    /** "All documents" for a party: Search with its name. */
    onSearch: ((String) -> Unit)? = null,
    /** Opens another document (the previous version), at a passage when given. */
    onOpenDocument: ((documentId: String, passage: Passage?) -> Unit)? = null,
) {
    val c = DocVaultTheme.colors
    val api = koinInject<IntelligenceApi>()
    val reminders = koinInject<Reminders>()
    val shareFile = rememberShareFile()
    val scope = rememberCoroutineScope()
    var compare by remember(doc.id) { mutableStateOf<CompareDto?>(null) }
    var compareOpen by remember { mutableStateOf(false) }
    var contactsFor by remember { mutableStateOf<EntityRefDto?>(null) }
    var draftPurpose by remember { mutableStateOf<String?>(null) }
    var remindFor by remember { mutableStateOf<FactDto?>(null) }
    LaunchedEffect(doc.id, doc.updatedAt) { runCatching { api.compare(doc.id) }.onSuccess { compare = it } }
    var intel by remember(doc.id) { mutableStateOf<IntelligenceDto?>(null) }
    var failed by remember(doc.id) { mutableStateOf(false) }
    var showDismissed by remember(doc.id) { mutableStateOf(false) }
    LaunchedEffect(doc.id, doc.updatedAt) {
        runCatching { api.forDocument(doc.id, includeDismissed = true) }
            .onSuccess { intel = it; failed = false }
            .onFailure { failed = intel == null }
    }

    fun verdict(f: FactDto, status: String) = scope.launch {
        runCatching { api.update(f.id, UpdateFactRequest(status = status)) }.onSuccess { updated ->
            val now = intel ?: return@onSuccess
            val next = now.copy(facts = now.facts.map { if (it.id == f.id) updated else it })
            intel = next
            // The summary's brief shows what isn't dismissed.
            seen[doc.id] = next.copy(facts = next.facts.filter { it.status != "dismissed" })
        }
    }

    Column(
        Modifier.padding(horizontal = if (inPanel) DvSpace.s4 else DvSpace.pageInset).padding(bottom = DvSpace.s6).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(DvSpace.s2),
    ) {
        Text("Details", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(
            "Found in this document by AI · may contain errors · not legal, tax or financial advice. Tap an item to see the passage.",
            style = DocVaultTheme.type.meta, color = c.textSecondary,
        )
        compare?.previous?.let { prev ->
            TextButton(onClick = { compareOpen = true }) {
                Text("Compare with the previous version (${prev.title.lineSequence().first().take(40)})", style = DocVaultTheme.type.label, color = c.brandPrimary)
            }
        }
        val i = intel
        when {
            i == null && failed -> Text("Details aren't available offline yet. Open this document online once to load them.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
            i == null -> Text("Loading details…", style = DocVaultTheme.type.meta, color = c.textSecondary)
            i.facts.none { it.status != "dismissed" } && i.status == "pending" ->
                Text("Still reading this document. Details appear here when it's done.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
            i.facts.isEmpty() -> Text("No details were found in this document.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
            else -> {
                val today = remember { todayLocal() }
                detailSections(i.facts).forEach { section ->
                    Text(section.title, style = DocVaultTheme.type.label, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s2).semantics { heading() })
                    section.facts.forEach { f ->
                        DetailItem(
                            f, today,
                            onOpen = { onOpenPassage(Passage(f.page, f.charStart, f.charEnd)) },
                            onConfirm = { verdict(f, "confirmed"); Unit }.takeIf { f.status == "suggested" },
                            onDismiss = { verdict(f, "dismissed"); Unit },
                            onCopy = if (f.kind == "identifier" || f.kind == "place") ({ onCopy(f.valueText) }) else null,
                            actions = actionsFor(f, i.docType, i.entities, today).filter { it !is DocAction.AllWith || onSearch != null },
                            onAction = { a ->
                                when (a) {
                                    is DocAction.Remind -> remindFor = a.fact
                                    is DocAction.AddToCalendar -> a.fact.valueDate?.let(Ymd::parse)?.let { d ->
                                        val ics = icsFor(
                                            uid = a.fact.id, title = "${doc.title.lineSequence().first().take(80)}: ${a.fact.label}", date = d,
                                            description = "“${a.fact.quote}” (page ${a.fact.page})", stamp = icsStamp(),
                                        )
                                        shareFile(ics.encodeToByteArray(), "${a.fact.label.replace(' ', '-').lowercase()}.ics", "text/calendar")
                                    }
                                    is DocAction.FindContact -> contactsFor = a.entity
                                    is DocAction.AllWith -> onSearch?.invoke("with ${a.name}")
                                    is DocAction.DraftEmail -> draftPurpose = a.purpose
                                }
                            },
                        )
                    }
                }
                val dismissed = i.facts.filter { it.status == "dismissed" }
                if (dismissed.isNotEmpty()) {
                    TextButton(onClick = { showDismissed = !showDismissed }) {
                        Text(if (showDismissed) "Hide dismissed (${dismissed.size})" else "Show dismissed (${dismissed.size})", style = DocVaultTheme.type.label, color = c.brandPrimary)
                    }
                    if (showDismissed) dismissed.forEach { f ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${f.label}: ${display(f)}", style = DocVaultTheme.type.bodySmall, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            TextButton(onClick = { verdict(f, "suggested") }) { Text("Restore", style = DocVaultTheme.type.label, color = c.brandPrimary) }
                        }
                    }
                }
            }
        }
    }
    remindFor?.let { f ->
        val date = f.valueDate?.let(Ymd::parse)
        if (date == null) remindFor = null
        else LeadTimeDialog(
            app.docvault.platform.formatYmd(date),
            options = leadTimeOptions(f.leadDays),
            onPick = { days ->
                scope.launch { reminders.add(doc.id, doc.title.lineSequence().first(), f.label.lowercase(), date, days, factId = f.id) }
                remindFor = null
            },
            onDismiss = { remindFor = null },
        )
    }
    contactsFor?.let { ContactsSheet(it, onCopy, onDismiss = { contactsFor = null }) }
    draftPurpose?.let { DraftEmailSheet(doc.id, it, onDismiss = { draftPurpose = null }) }
    val cmp = compare
    if (compareOpen && cmp != null) {
        CompareSheet(
            cmp,
            onOpenPassage = { compareOpen = false; onOpenPassage(it) },
            onOpenPrevious = { f ->
                compareOpen = false
                cmp.previous?.let { p -> onOpenDocument?.invoke(p.id, f?.let { Passage(it.page, it.charStart, it.charEnd) }) }
            },
            onDismiss = { compareOpen = false },
        )
    }
}

/** UTC now as an iCalendar DTSTAMP ("20261009T101500Z"). */
internal fun icsStamp(): String =
    kotlin.time.Clock.System.now().toString().take(19).replace("-", "").replace(":", "") + "Z"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailItem(
    f: FactDto,
    today: Ymd,
    onOpen: () -> Unit,
    onConfirm: (() -> Unit)?,
    onDismiss: () -> Unit,
    onCopy: (() -> Unit)?,
    actions: List<DocAction> = emptyList(),
    onAction: (DocAction) -> Unit = {},
) {
    val c = DocVaultTheme.colors
    val date = f.valueDate?.let(Ymd::parse)
    Column(Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.sm))) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin)
                .clickable(role = Role.Button, onClickLabel = "Show on page ${f.page}", onClick = onOpen)
                .padding(horizontal = DvSpace.s3, vertical = DvSpace.s2),
        ) {
            f.note?.let { Text(it, style = DocVaultTheme.type.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = if (f.kind == "review_item") c.statusWarning else c.textPrimary) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f.label, style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.weight(1f))
                Text("p.${f.page}", style = DocVaultTheme.type.label, color = c.brandPrimary)
            }
            if (f.kind != "review_item" && f.kind != "obligation") {
                Text(display(f), style = DocVaultTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = c.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (date != null) Text(countdown(today, date), style = DocVaultTheme.type.meta, color = if (date < today) c.textSecondary else c.brandPrimary)
            Text("“${f.quote}”", style = DocVaultTheme.type.meta, color = c.textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (actions.isNotEmpty()) {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = DvSpace.s1)) {
                actions.forEach { a -> TextButton(onClick = { onAction(a) }) { Text(a.label, style = DocVaultTheme.type.label, color = c.brandPrimary) } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = DvSpace.s1), verticalAlignment = Alignment.CenterVertically) {
            when {
                f.status == "confirmed" || f.status == "edited" ->
                    Text(if (f.status == "edited") "Corrected by you" else "Confirmed", style = DocVaultTheme.type.label, color = c.statusSuccess, modifier = Modifier.padding(start = DvSpace.s2))
                f.needsReview -> Text("Check this", style = DocVaultTheme.type.label, color = c.statusWarning, modifier = Modifier.padding(start = DvSpace.s2))
            }
            Row(Modifier.weight(1f)) {}
            onCopy?.let { TextButton(onClick = it) { Text("Copy", style = DocVaultTheme.type.label, color = c.brandPrimary) } }
            onConfirm?.let { TextButton(onClick = it) { Text("Correct", style = DocVaultTheme.type.label, color = c.brandPrimary) } }
            TextButton(onClick = onDismiss) { Text("Dismiss", style = DocVaultTheme.type.label, color = c.textSecondary) }
        }
    }
}

/** Phones: Details as a sheet. */
@Composable
fun DetailsSheet(
    doc: DocumentDto,
    onOpenPassage: (Passage) -> Unit,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
    onSearch: ((String) -> Unit)? = null,
    onOpenDocument: ((String, Passage?) -> Unit)? = null,
) {
    DvSheet(onDismiss) { DetailsContent(doc, onOpenPassage, onCopy, onSearch = onSearch, onOpenDocument = onOpenDocument) }
}
