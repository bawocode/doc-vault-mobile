package app.docvault.ui.viewer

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import app.docvault.data.device.Reminders
import app.docvault.data.documents.DocumentDto
import app.docvault.data.intelligence.FactDto
import app.docvault.data.intelligence.IntelligenceApi
import app.docvault.data.intelligence.IntelligenceDto
import app.docvault.data.intelligence.UpdateFactRequest
import app.docvault.platform.Ymd
import app.docvault.platform.formatYmd
import app.docvault.platform.localDateTimeMillis
import app.docvault.platform.todayLocal
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.math.abs
import kotlin.math.roundToLong

/** A passage in the document: page and page-text offsets (the viewer scrolls there and highlights it). */
data class Passage(val page: Int, val start: Int, val end: Int)

/** Last intelligence fetched per document this session, so reopening (or going offline) still shows it. */
internal val seen = mutableMapOf<String, IntelligenceDto>()

/**
 * The document's intelligence, refreshed whenever the card changes (extraction finishing bumps it).
 * Null until known; failures keep the last copy.
 */
@Composable
fun rememberIntelligence(doc: DocumentDto): IntelligenceDto? {
    val api = koinInject<IntelligenceApi>()
    var intel by remember(doc.id) { mutableStateOf(seen[doc.id]) }
    LaunchedEffect(doc.id, doc.updatedAt, doc.status) {
        if (doc.status != "ready" && doc.status != "processing") return@LaunchedEffect
        runCatching { api.forDocument(doc.id) }.onSuccess { seen[doc.id] = it; intel = it }
    }
    return intel
}

/**
 * "What you need to know" (Document Intelligence P1): money, dates with countdowns and reminders, who's
 * involved, terms, and items worth reviewing, each with the exact passage it came from (tap → that
 * passage, highlighted). Items the extractor was unsure of ask to be checked. Never advice.
 */
@Composable
fun BriefSection(
    doc: DocumentDto,
    intel: IntelligenceDto?,
    onOpenPassage: (Passage) -> Unit,
    onChanged: (IntelligenceDto) -> Unit,
    onDetails: (() -> Unit)? = null,
) {
    val c = DocVaultTheme.colors
    if (intel == null) return
    if (intel.status == "pending" && intel.facts.isEmpty()) {
        Text("Finding what matters in this document…", style = DocVaultTheme.type.meta, color = c.textSecondary)
        return
    }
    if (intel.facts.isEmpty()) return
    val api = koinInject<IntelligenceApi>()
    val reminders = koinInject<Reminders>()
    val scope = rememberCoroutineScope()
    val set by remember(doc.id) { reminders.forDocument(doc.id) }.collectAsState(emptyList())
    val today = remember { todayLocal() }
    var remindFor by remember { mutableStateOf<FactDto?>(null) }
    var editDate by remember { mutableStateOf<FactDto?>(null) }

    fun verdict(f: FactDto, request: UpdateFactRequest) = scope.launch {
        runCatching { api.update(f.id, request) }.onSuccess { updated ->
            val facts = if (updated.status == "dismissed") intel.facts.filterNot { it.id == f.id } else intel.facts.map { if (it.id == f.id) updated else it }
            onChanged(intel.copy(facts = facts).also { seen[doc.id] = it })
        }
    }

    val groups = BriefGroups.of(intel.facts, today)
    Column(
        Modifier.fillMaxWidth().background(c.brandTint, RoundedCornerShape(DvRadius.md)).border(1.dp, c.brandTintBorder, RoundedCornerShape(DvRadius.md))
            .padding(DvSpace.s3),
        verticalArrangement = Arrangement.spacedBy(DvSpace.s2),
    ) {
        Text("What you need to know", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        groups.next?.let { (f, date) ->
            Text("Coming up: ${f.label} ${countdown(today, date)}", style = DocVaultTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = c.textPrimary)
        }
        groups.sections.forEach { (title, facts) ->
            Text(title, style = DocVaultTheme.type.label, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1))
            facts.forEach { f ->
                FactRow(
                    f, today,
                    reminderSet = set.any { it.factId == f.id },
                    onOpen = { onOpenPassage(Passage(f.page, f.charStart, f.charEnd)) },
                    onRemind = { remindFor = f },
                    onConfirm = { verdict(f, UpdateFactRequest(status = "confirmed")) },
                    onDismiss = { verdict(f, UpdateFactRequest(status = "dismissed")) },
                    onEditDate = { editDate = f },
                )
            }
        }
        Text(
            "AI-generated from this document · may contain errors · not legal, tax or financial advice. Tap an item to see where it says so.",
            style = DocVaultTheme.type.meta, color = c.textSecondary,
        )
        onDetails?.let { TextButton(onClick = it) { Text("See all details", style = DocVaultTheme.type.label, color = c.brandPrimary) } }
    }
    remindFor?.let { f ->
        val date = f.valueDate?.let(Ymd::parse)
        if (date == null) remindFor = null
        else LeadTimeDialog(
            formatYmd(date),
            options = leadTimeOptions(f.leadDays),
            onPick = { days ->
                scope.launch { reminders.add(doc.id, doc.title, f.label.lowercase(), date, days, factId = f.id) }
                remindFor = null
            },
            onDismiss = { remindFor = null },
        )
    }
    editDate?.let { f ->
        PickDateDialog(onPicked = { d -> verdict(f, UpdateFactRequest(valueDate = d.iso())); editDate = null }, onDismiss = { editDate = null })
    }
}

@Composable
private fun FactRow(
    f: FactDto,
    today: Ymd,
    reminderSet: Boolean,
    onOpen: () -> Unit,
    onRemind: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onEditDate: () -> Unit,
) {
    val c = DocVaultTheme.colors
    val date = f.valueDate?.let(Ymd::parse)
    Column(Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.sm))) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin)
                .clickable(role = Role.Button, onClickLabel = "Show on page ${f.page}", onClick = onOpen)
                .padding(horizontal = DvSpace.s3, vertical = DvSpace.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(f.label, style = DocVaultTheme.type.meta, color = c.textSecondary)
                Text(display(f), style = DocVaultTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = c.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (date != null) Text(countdown(today, date), style = DocVaultTheme.type.meta, color = if (date < today) c.textSecondary else c.brandPrimary)
                Text("“${f.quote}”", style = DocVaultTheme.type.meta, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text("p.${f.page}", style = DocVaultTheme.type.label, color = c.brandPrimary, modifier = Modifier.padding(start = DvSpace.s2))
        }
        val canRemind = date != null && date >= today
        if (f.needsReview || canRemind) {
            Row(Modifier.fillMaxWidth().padding(horizontal = DvSpace.s1), verticalAlignment = Alignment.CenterVertically) {
                if (f.needsReview) {
                    Text("Check this", style = DocVaultTheme.type.label, color = c.statusWarning, modifier = Modifier.padding(start = DvSpace.s2).weight(1f))
                    TextButton(onClick = onConfirm) { Text("Correct", style = DocVaultTheme.type.label, color = c.brandPrimary) }
                    if (date != null) TextButton(onClick = onEditDate) { Text("Fix date", style = DocVaultTheme.type.label, color = c.brandPrimary) }
                    TextButton(onClick = onDismiss) { Text("Wrong", style = DocVaultTheme.type.label, color = c.textSecondary) }
                } else {
                    Row(Modifier.weight(1f)) {}
                }
                if (canRemind && !f.needsReview) {
                    if (reminderSet) Text("Reminder set", style = DocVaultTheme.type.label, color = c.statusSuccess, modifier = Modifier.padding(DvSpace.s2))
                    else TextButton(onClick = onRemind) { Text("Remind me", style = DocVaultTheme.type.label, color = c.brandPrimary) }
                }
            }
        }
    }
}

/** The brief's sections, in reading order; empty sections are left out. */
internal data class BriefGroups(val next: Pair<FactDto, Ymd>?, val sections: List<Pair<String, List<FactDto>>>) {
    companion object {
        private val ORDER = listOf(
            "date_event" to "Important dates",
            "amount" to "Money",
            "party" to "Who's involved",
            "identifier" to "Reference numbers",
            "term" to "Terms",
            "obligation" to "Your obligations",
            "review_item" to "Items to review",
        )

        fun of(facts: List<FactDto>, today: Ymd): BriefGroups {
            val live = facts.filter { it.status != "dismissed" }
            val next = live.mapNotNull { f -> f.valueDate?.let(Ymd::parse)?.let { f to it } }.filter { it.second >= today }.minByOrNull { it.second }
            val sections = ORDER.mapNotNull { (kind, title) ->
                val items = live.filter { it.kind == kind }
                val sorted = if (kind == "date_event") items.sortedBy { it.valueDate ?: "9999" } else items
                sorted.takeIf { it.isNotEmpty() }?.let { title to it }
            }
            return BriefGroups(next, sections)
        }
    }
}

/** The value as a person reads it: "£1,200.00", "18 Mar 2027", or the text. */
internal fun display(f: FactDto): String {
    f.valueDate?.let(Ymd::parse)?.let { return formatYmd(it) }
    if (f.kind == "amount" && f.valueNum != null) return money(f.valueNum, f.currency)
    return f.valueText
}

internal fun money(amount: Double, currency: String?): String {
    val symbol = when (currency) { "GBP" -> "£"; "USD" -> "$"; "EUR" -> "€"; "NGN" -> "₦"; null -> ""; else -> "$currency " }
    val cents = (abs(amount) * 100).roundToLong()
    val whole = (cents / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    val frac = (cents % 100).toString().padStart(2, '0')
    return (if (amount < 0) "-" else "") + symbol + whole + if (frac == "00" && cents >= 10_000_000) "" else ".$frac"
}

/** "today", "tomorrow", "in 23 days", "in 5 months", "passed 3 days ago". */
internal fun countdown(today: Ymd, date: Ymd): String {
    val days = ((localDateTimeMillis(date, 12) - localDateTimeMillis(today, 12)) / 86_400_000.0).let { kotlin.math.round(it).toLong() }
    return when {
        days == 0L -> "today"
        days == 1L -> "tomorrow"
        days in 2..59 -> "in $days days"
        days >= 60 -> "in ${days / 30} months"
        days == -1L -> "passed yesterday"
        days > -60 -> "passed ${-days} days ago"
        else -> "passed on ${formatYmd(date)}"
    }
}
