package app.docvault.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import app.docvault.data.device.DateFinder
import app.docvault.data.device.DateMention
import app.docvault.data.device.Reminder
import app.docvault.data.device.Reminders
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.LibraryStore
import app.docvault.platform.Ymd
import app.docvault.platform.formatYmd
import app.docvault.platform.todayLocal
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private val LEAD_TIMES = listOf(0 to "On the day", 1 to "1 day before", 3 to "3 days before", 7 to "1 week before")

/**
 * Summary section: dates found in the document ("due by 2 Nov 2026 · Remind me"), the reminders
 * already set, and "Add a reminder…" for any date.
 */
@Composable
fun DateRemindersSection(doc: DocumentDto, showFoundDates: Boolean = true) {
    val c = DocVaultTheme.colors
    val reminders = koinInject<Reminders>()
    val scope = rememberCoroutineScope()
    val set by remember(doc.id) { reminders.forDocument(doc.id) }.collectAsState(emptyList())
    val today = remember { todayLocal() }
    val mentions = remember(doc.title, doc.summary, doc.keyPoints) {
        DateFinder.find(doc.title, doc.summary, *doc.keyPoints.map { it.text }.toTypedArray()).filter { it.date >= today }
    }.takeIf { showFoundDates }.orEmpty()
    var asking by remember { mutableStateOf<DateMention?>(null) }
    var picking by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
        Text(if (showFoundDates) "Dates & reminders" else "Reminders", style = DocVaultTheme.type.label, color = c.textSecondary)
        mentions.forEach { m ->
            val already = set.any { it.title.endsWith(formatYmd(m.date)) }
            Row(
                Modifier.fillMaxWidth().background(c.bgSubtle, RoundedCornerShape(DvRadius.md)).padding(start = DvSpace.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = DvSpace.s2)) {
                    Text(formatYmd(m.date), style = DocVaultTheme.type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = c.textPrimary)
                    Text(m.context, style = DocVaultTheme.type.meta, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (already) Text("Reminder set", style = DocVaultTheme.type.label, color = c.statusSuccess, modifier = Modifier.padding(end = DvSpace.s3))
                else TextButton(onClick = { asking = m }) { Text("Remind me", style = DocVaultTheme.type.label, color = c.brandPrimary) }
            }
        }
        set.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(DvIcons.Check, contentDescription = null, tint = c.statusSuccess, modifier = Modifier.size(18.dp))
                Text(r.title.substringAfter(" · "), style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.weight(1f).padding(start = DvSpace.s2))
                IconButton(onClick = { scope.launch { reminders.delete(r) } }) { Icon(DvIcons.Close, contentDescription = "Remove reminder", tint = c.textSecondary) }
            }
        }
        if (showFoundDates && mentions.isEmpty() && set.isEmpty()) {
            Text("No upcoming dates found in this document.", style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
        TextButton(onClick = { picking = true }) { Text("Add a reminder…", style = DocVaultTheme.type.label, color = c.brandPrimary) }
    }
    asking?.let { m ->
        LeadTimeDialog(formatYmd(m.date), onPick = { days ->
            scope.launch { reminders.add(doc.id, doc.title, labelOf(m.context), m.date, days) }
            asking = null
        }, onDismiss = { asking = null })
    }
    if (picking) {
        PickDateDialog(onPicked = { date ->
            picking = false
            asking = DateMention(date, "Reminder")
        }, onDismiss = { picking = false })
    }
}

/** "due", "expires", "renewal"… from the words before the date; the reminder reads "Gas Bill · due 2 Nov 2026". */
internal fun labelOf(context: String): String {
    val words = context.lowercase()
    if (Regex("\\b(due|pay|paid|payable|payment)\\b").containsMatchIn(words)) return "due"
    return listOf("expires", "expiry", "renewal", "renew", "deadline", "ends", "starts").firstOrNull { it in words } ?: "date"
}

/** Lead-time choices for a reminder: the document type's suggestions first (passport: 6 months, 30 days). */
internal fun leadTimeOptions(suggested: List<Int>?): List<Pair<Int, String>> {
    if (suggested.isNullOrEmpty()) return LEAD_TIMES
    val days = (suggested + 0).distinct().sortedDescending()
    return days.map { it to leadLabel(it) }
}

internal fun leadLabel(days: Int) = when {
    days == 0 -> "On the day"
    days == 1 -> "1 day before"
    days % 30 == 0 && days >= 60 -> "${days / 30} months before"
    days % 7 == 0 && days >= 7 -> if (days == 7) "1 week before" else "${days / 7} weeks before"
    else -> "$days days before"
}

@Composable
internal fun LeadTimeDialog(date: String, onPick: (Int) -> Unit, onDismiss: () -> Unit, options: List<Pair<Int, String>> = LEAD_TIMES) {
    val c = DocVaultTheme.colors
    var choice by remember { mutableIntStateOf(options.firstOrNull { it.first == 3 }?.first ?: options.first().first) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgSurface,
        title = { Text("Remind me about $date", style = DocVaultTheme.type.section) },
        text = {
            Column {
                options.forEach { (days, label) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin).selectable(choice == days, role = Role.RadioButton) { choice = days },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(choice == days, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.brandPrimary))
                        Text(label, style = DocVaultTheme.type.body, modifier = Modifier.padding(start = DvSpace.s2))
                    }
                }
                Text("At 9:00 on this phone.", style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s2))
            }
        },
        dismissButton = { DvButton("Cancel", onDismiss, variant = ButtonVariant.Secondary, fullWidth = false) },
        confirmButton = { DvButton("Set reminder", { onPick(choice) }, fullWidth = false) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickDateDialog(onPicked: (Ymd) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { ms ->
                    // The picker returns UTC midnight of the chosen day.
                    val days = ms / 86_400_000L
                    onPicked(civilFromDays(days))
                }
            }, enabled = state.selectedDateMillis != null) { Text("Next") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

/** Days since 1970-01-01 → calendar date (Howard Hinnant's civil_from_days). */
internal fun civilFromDays(days: Long): Ymd {
    val z = days + 719_468
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
    val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
    val y = (yoe + era * 400 + if (m <= 2) 1 else 0).toInt()
    return Ymd(y, m, d)
}

class RemindersViewModel(private val reminders: Reminders, library: LibraryStore) : ViewModel() {
    val items: StateFlow<List<Pair<Reminder, Boolean>>> = combine(reminders.all(), library.feed()) { rs, docs ->
        val ids = docs.mapTo(HashSet()) { it.id }
        rs.map { it to (it.documentId in ids) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(r: Reminder) = viewModelScope.launch { reminders.delete(r) }
}

/** Profile › Reminders: everything coming up, soonest first. */
@Composable
fun RemindersScreen(vm: RemindersViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val c = DocVaultTheme.colors
    val items by vm.items.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = DvSpace.s1, vertical = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(DvIcons.Back, contentDescription = "Back", tint = c.textPrimary) }
            Text("Reminders", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        }
        if (items.isEmpty()) {
            Text(
                "No reminders yet. Open a document's Summary and tap Remind me next to a date.",
                style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(DvSpace.pageInset),
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(DvSpace.s2), modifier = Modifier.padding(horizontal = DvSpace.pageInset)) {
            items(items, key = { it.first.id }) { (r, exists) ->
                Row(
                    Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.md)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md))
                        .clickable(enabled = exists, role = Role.Button, onClickLabel = "Open document") { onOpen(r.documentId) }
                        .padding(start = DvSpace.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(vertical = DvSpace.s3)) {
                        Text(r.title, style = DocVaultTheme.type.body, color = c.textPrimary)
                        Text(
                            if (exists) "Notifies ${app.docvault.platform.formatShortDate(kotlin.time.Instant.fromEpochMilliseconds(r.notifyAt).toString())}" else "Document deleted",
                            style = DocVaultTheme.type.meta, color = c.textSecondary,
                        )
                    }
                    IconButton(onClick = { vm.delete(r) }) { Icon(DvIcons.Close, contentDescription = "Remove reminder", tint = c.textSecondary) }
                }
            }
        }
    }
}
