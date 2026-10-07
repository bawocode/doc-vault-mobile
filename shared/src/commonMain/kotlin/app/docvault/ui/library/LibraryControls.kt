package app.docvault.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace

/** Sort menu and filter chips under the search bar. */
@Composable
fun SortAndFilters(view: LibraryView, onChange: (LibraryView) -> Unit) {
    val c = DocVaultTheme.colors
    var menu by remember { mutableStateOf(false) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = DvSpace.pageInset),
        horizontalArrangement = Arrangement.spacedBy(DvSpace.s2),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = DvSpace.s1),
    ) {
        item {
            Box {
                FilterChip(
                    selected = view.sort != LibrarySort.Newest,
                    onClick = { menu = true },
                    label = { Text("Sort: ${view.sort.label}") },
                    trailingIcon = { Text("▾", style = DocVaultTheme.type.label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.brandTint, selectedLabelColor = c.brandPressed),
                    modifier = Modifier.semantics { contentDescription = "Sort by ${view.sort.label}. Change sort order" },
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    LibrarySort.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(s.label) },
                            leadingIcon = { if (s == view.sort) Icon(DvIcons.Check, contentDescription = null) },
                            onClick = { menu = false; onChange(view.copy(sort = s)) },
                        )
                    }
                }
            }
        }
        items(LibraryFilter.entries) { f ->
            val on = f in view.filters
            FilterChip(
                selected = on,
                onClick = { onChange(view.copy(filters = if (on) view.filters - f else view.filters + f)) },
                label = { Text(f.label) },
                leadingIcon = if (on) ({ Icon(DvIcons.Check, contentDescription = null) }) else null,
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.brandTint, selectedLabelColor = c.brandPressed, selectedLeadingIconColor = c.brandPressed),
            )
        }
    }
}

/** "Continue reading": recently opened documents, reopening where you stopped. */
@Composable
fun ContinueReadingRow(items: List<RecentItem>, onOpen: (RecentItem) -> Unit) {
    val c = DocVaultTheme.colors
    Column(Modifier.padding(top = DvSpace.s2)) {
        Text(
            "Continue reading", style = DocVaultTheme.type.label, color = c.textSecondary,
            modifier = Modifier.padding(horizontal = DvSpace.pageInset).semantics { heading() },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = DvSpace.pageInset, vertical = DvSpace.s2),
            horizontalArrangement = Arrangement.spacedBy(DvSpace.s2),
        ) {
            items(items, key = { it.id }) { r ->
                Column(
                    Modifier.width(180.dp).background(c.bgSurface, RoundedCornerShape(DvRadius.md)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md))
                        .clickable(role = Role.Button, onClickLabel = r.page?.let { "Open at page $it" } ?: "Open") { onOpen(r) }
                        .padding(DvSpace.s3),
                ) {
                    Text(r.title, style = DocVaultTheme.type.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(LibraryCopy.kindName(r.fileType), r.page?.let { "page $it" }).joinToString(" · "),
                        style = DocVaultTheme.type.meta, color = c.textSecondary,
                    )
                }
            }
        }
    }
}

/** Filters left nothing: say so, with a way out. */
@Composable
fun NoMatches(onClear: () -> Unit) {
    val c = DocVaultTheme.colors
    Column(Modifier.fillMaxWidth().padding(DvSpace.s7), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("No documents match these filters", style = DocVaultTheme.type.section, color = c.textPrimary)
        TextButton(onClick = onClear) { Text("Clear filters", style = DocVaultTheme.type.label, color = c.brandPrimary) }
    }
}
