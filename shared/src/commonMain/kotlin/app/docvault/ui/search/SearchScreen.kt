package app.docvault.ui.search

import app.docvault.ui.components.DvSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocType
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.SearchFilters
import app.docvault.data.search.SearchRow
import app.docvault.ui.components.BannerTone
import app.docvault.ui.components.DvBanner
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.library.CardModel
import app.docvault.ui.library.DocumentThumbnail
import app.docvault.ui.library.LibraryCopy
import app.docvault.ui.library.buildCards
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.theme.tabular
import app.docvault.ui.viewer.ViewerTarget
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** Search (SCR-p13–17). The query and results survive opening a result and coming back (VIEW-4). */
@Composable
fun SearchScreen(
    vm: SearchViewModel,
    onOpen: (ViewerTarget) -> Unit,
    onCancel: () -> Unit,
    onAsk: ((String) -> Unit)? = null,
    /** Start with this query (once; coming back to the results keeps what the user typed since). */
    initialQuery: String? = null,
) {
    LaunchedEffect(initialQuery) { if (!initialQuery.isNullOrBlank() && vm.state.value.query.isBlank()) vm.onQuery(initialQuery) }
    val state by vm.state.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    var filtersOpen by remember { mutableStateOf(false) }
    Column {
        Box(Modifier.weight(1f)) {
            SearchContent(
                state = state,
                categories = categories,
                libraryCount = produceState(0) { value = vm.libraryCount() }.value,
                onQuery = vm::onQuery,
                onOpen = { target ->
                    vm.remember()
                    onOpen(target)
                },
                onCancel = onCancel,
                onFilters = { filtersOpen = true },
                onSubmit = vm::submit,
                onAsk = onAsk,
                onClearFilters = { vm.onFilters(SearchFilters()) },
            )
        }
        // Free accounts: a banner under the results (decision 2026-10-09).
        app.docvault.ui.ads.AdSlot()
    }
    if (filtersOpen) {
        FiltersSheet(state.filters, categories, onApply = { vm.onFilters(it); filtersOpen = false }, onDismiss = { filtersOpen = false })
    }
}

@Composable
fun SearchContent(
    state: SearchState,
    categories: List<CategoryDto>,
    libraryCount: Int,
    onQuery: (String) -> Unit,
    onOpen: (ViewerTarget) -> Unit,
    onCancel: () -> Unit,
    onFilters: () -> Unit,
    onClearFilters: () -> Unit,
    autoFocus: Boolean = true,
    onSubmit: () -> Unit = {},
    onAsk: ((String) -> Unit)? = null,
) {
    val c = DocVaultTheme.colors
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Row(Modifier.fillMaxWidth().padding(start = DvSpace.s4, end = DvSpace.s2, top = DvSpace.s4), verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = state.query,
                onValueChange = onQuery,
                placeholder = { Text("Search your documents") },
                leadingIcon = { Icon(DvIcons.Search, contentDescription = null, tint = c.textSecondary) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                shape = RoundedCornerShape(DvRadius.md),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = c.bgSurface, unfocusedContainerColor = c.bgSurface,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            TextButton(onClick = onCancel) { Text(LibraryCopy.CANCEL, style = DocVaultTheme.type.section) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
            val n = state.filters.count
            FilterChip(if (n > 0) "Filters · $n" else "Filters", selected = n > 0, onClick = onFilters)
            if (state.hasQuery) {
                val countLine = buildString {
                    append(if (state.keywordCount == 1) "1 keyword match" else "${state.keywordCount} keyword matches")
                    if (state.offline) append(" on this phone")
                    if (state.relatedPending && !state.offline) append(" · Finding related…")
                }
                Text(countLine, style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary, modifier = Modifier.padding(start = DvSpace.s3))
            }
        }
        if (state.offline && state.hasQuery) {
            DvBanner(
                "Keyword search only.",
                "Results by meaning will appear when you're back online. Searching the $libraryCount documents saved on this phone.",
                BannerTone.Info,
                Modifier.padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s1),
            )
        }
        when {
            !state.hasQuery -> RecentSearches(state.recent, onQuery)
            state.list.keyword.isEmpty() && state.list.related.isEmpty() && state.settled && state.facts?.items.isNullOrEmpty() ->
                Column {
                    state.facts?.let { f ->
                        Column(Modifier.padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2)) {
                            FactResults(f, state.readingQuestion, onOpen, onAsk, state.query)
                        }
                    }
                    NoResults(state, onClearFilters, onQuery)
                }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = DvSpace.pageInset, end = DvSpace.pageInset, top = DvSpace.s2, bottom = DvSpace.s7),
                verticalArrangement = Arrangement.spacedBy(DvSpace.stackGap),
            ) {
                state.facts?.let { f ->
                    item(key = "facts") { FactResults(f, state.readingQuestion, onOpen, onAsk, state.query) }
                }
                items(state.list.keyword, key = { it.documentId }) { row ->
                    state.docs[row.documentId]?.let { doc -> SearchResultCard(doc, row, categories, onOpen) }
                }
                if (state.list.related.isNotEmpty()) {
                    item(key = "related-divider") { RelatedDivider() }
                    items(state.list.related, key = { it.documentId }) { row ->
                        state.docs[row.documentId]?.let { doc -> SearchResultCard(doc, row, categories, onOpen) }
                    }
                }
                if (state.relatedUnavailable && !state.offline && state.settled) {
                    item(key = "related-unavailable") {
                        Text(
                            "Results by meaning aren't available right now. Keyword results are complete.",
                            style = DocVaultTheme.type.meta,
                            color = DocVaultTheme.colors.textSecondary,
                            modifier = Modifier.padding(vertical = DvSpace.s2),
                        )
                    }
                }
            }
        }
    }
}

/** DocumentCard / Search result (DS-4): the snippet replaces the summary, matched words highlighted. */
@Composable
fun SearchResultCard(doc: DocumentDto, row: SearchRow, categories: List<CategoryDto>, onOpen: (ViewerTarget) -> Unit) {
    val c = DocVaultTheme.colors
    val card = remember(doc, categories) { buildCards(listOf(doc), emptyList(), emptyMap(), emptyMap(), categories).first() }
    val passage = row.passage
    val page = passage?.page ?: 1
    val heading = passage?.headingPath?.lastOrNull()
    val target = ViewerTarget(doc.id, page, passage?.charRange, ViewerTarget.Origin.Search, heading)
    val meta = buildList {
        add(LibraryCopy.kindName(doc.fileType))
        doc.pageCount?.let { add(LibraryCopy.pages(it)) }
        if (passage != null) add("Page $page")
        heading?.let { add(it) }
    }.joinToString(" · ")
    Column(
        Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.lg))
            .border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.lg))
            .clickable(onClickLabel = "Open page $page", role = Role.Button) { onOpen(target) }
            .padding(DvSpace.s4)
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append(doc.title).append(", ").append(meta)
                    passage?.let { append(". ").append(it.snippet.text) }
                }
            },
    ) {
        Row {
            DocumentThumbnail(card)
            Column(Modifier.weight(1f).padding(start = DvSpace.s3)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(doc.title, style = DocVaultTheme.type.cardTitle, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    (card as? CardModel.Ready)?.category?.let {
                        Text(it, style = DocVaultTheme.type.label, color = c.brandPressed, modifier = Modifier.padding(start = DvSpace.s2)
                            .background(c.brandTint, RoundedCornerShape(DvRadius.pill)).padding(horizontal = DvSpace.s2, vertical = 2.dp))
                    }
                }
                Text(meta, style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1))
            }
        }
        if (row.relatedLabel != null) {
            Text("Related: ${row.relatedLabel}", style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(top = DvSpace.s2))
        }
        passage?.let { p ->
            Text(
                buildAnnotatedString {
                    append(p.snippet.text)
                    p.snippet.highlights.forEach { r ->
                        if (r.first >= 0 && r.last < p.snippet.text.length) addStyle(SpanStyle(background = c.highlightPassage, color = c.textPrimary), r.first, r.last + 1)
                    }
                },
                style = DocVaultTheme.type.bodySmall,
                color = c.textBody,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = DvSpace.s2),
            )
            Text("Open page $page →", style = DocVaultTheme.type.label, color = c.brandPrimary, modifier = Modifier.padding(top = DvSpace.s2))
        }
    }
}

/** Divider between keyword matches and meaning-based matches (ADR-0002, Mode A). */
@Composable
private fun RelatedDivider() {
    val c = DocVaultTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = DvSpace.s3), verticalAlignment = Alignment.CenterVertically) {
        Text("Related by meaning", style = DocVaultTheme.type.label, color = c.textSecondary, modifier = Modifier.semantics { heading() })
        Box(Modifier.weight(1f).padding(start = DvSpace.s3).height(1.dp).background(c.borderDefault))
    }
}

@Composable
private fun RecentSearches(recent: List<String>, onQuery: (String) -> Unit, inset: Boolean = true) {
    val c = DocVaultTheme.colors
    if (recent.isEmpty()) return
    Column(Modifier.padding(horizontal = if (inset) DvSpace.pageInset else 0.dp, vertical = DvSpace.s3)) {
        Text("Recent searches", style = DocVaultTheme.type.label, color = c.textSecondary, modifier = Modifier.semantics { heading() })
        recent.forEach { q ->
            Text(q, style = DocVaultTheme.type.body, color = c.textPrimary, modifier = Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin)
                .clickable(role = Role.Button) { onQuery(q) }.padding(vertical = DvSpace.s3))
        }
    }
}

@Composable
private fun NoResults(state: SearchState, onClearFilters: () -> Unit, onQuery: (String) -> Unit) {
    val c = DocVaultTheme.colors
    Column(Modifier.padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s4), verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
        Text("No matches for \"${state.query.trim()}\"", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.semantics { heading() })
        Text(
            if (state.filters.count > 0) "Nothing that matches your filters mentions this. Try different words, or widen the search."
            else "Nothing in your documents mentions this. Try different words.",
            style = DocVaultTheme.type.bodySmall, color = c.textBody,
        )
        if (state.filters.count > 0) DvButton("Search all categories and types", onClearFilters, fullWidth = false)
        RecentSearches(state.recent.filter { it != state.query.trim() }, onQuery, inset = false)
        Text(
            "Scanned documents are searched too, but words may be misread. Opening the file and using \"Find in document\" can help.",
            style = DocVaultTheme.type.meta, color = c.textSecondary,
        )
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = DocVaultTheme.colors
    Text(
        label,
        style = DocVaultTheme.type.bodySmall,
        color = if (selected) c.bgSurface else c.textPrimary,
        modifier = Modifier.heightIn(min = DvSize.chip)
            .background(if (selected) c.textPrimary else c.bgSurface, RoundedCornerShape(DvRadius.pill))
            .border(1.dp, if (selected) c.textPrimary else c.borderDefault, RoundedCornerShape(DvRadius.pill))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = DvSpace.s3, vertical = DvSpace.s2),
    )
}

/** Filter results (SCR-p15): category, type, date added. Applied inside both queries (SRCH-3). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FiltersSheet(initial: SearchFilters, categories: List<CategoryDto>, onApply: (SearchFilters) -> Unit, onDismiss: () -> Unit) {
    val c = DocVaultTheme.colors
    var f by remember { mutableStateOf(initial) }
    DvSheet(onDismiss) {
        Column(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6), verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Filter results", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.weight(1f).semantics { heading() })
                TextButton(onClick = { f = SearchFilters() }) { Text("Clear all", style = DocVaultTheme.type.label) }
            }
            Text("Category", style = DocVaultTheme.type.label, color = c.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                categories.forEach { cat ->
                    FilterChip(cat.name, cat.id in f.categoryIds) {
                        f = f.copy(categoryIds = if (cat.id in f.categoryIds) f.categoryIds - cat.id else f.categoryIds + cat.id)
                    }
                }
            }
            Text("Document type", style = DocVaultTheme.type.label, color = c.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                DocType.entries.forEach { t ->
                    FilterChip(t.label, t in f.types) { f = f.copy(types = if (t in f.types) f.types - t else f.types + t) }
                }
            }
            Text("Date added", style = DocVaultTheme.type.label, color = c.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                val now = Clock.System.now()
                val last90 = (now - 90.days).toString()
                val thisYear = now.toString().take(4) + "-01-01T00:00:00Z"
                FilterChip("Any time", f.addedFrom == null) { f = f.copy(addedFrom = null, addedTo = null) }
                FilterChip("Last 90 days", f.addedFrom == last90 || (f.addedFrom != null && f.addedFrom != thisYear)) { f = f.copy(addedFrom = last90, addedTo = null) }
                FilterChip("This year", f.addedFrom == thisYear) { f = f.copy(addedFrom = thisYear, addedTo = null) }
            }
            DvButton("Show results", { onApply(f) }, modifier = Modifier.padding(top = DvSpace.s3))
        }
    }
}

