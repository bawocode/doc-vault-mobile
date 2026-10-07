package app.docvault.ui.categories

import app.docvault.ui.adaptive.CARD_MIN_WIDTH
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.LibraryMessage
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.components.DvTextField
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.library.CardActions
import app.docvault.ui.library.CardModel
import app.docvault.ui.library.ChoiceChip
import app.docvault.ui.library.DocumentCard
import app.docvault.ui.library.LibraryCopy
import app.docvault.ui.library.MoveToCategorySheet
import app.docvault.ui.library.buildCards
import app.docvault.ui.theme.CategoryColor
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.theme.tabular
import app.docvault.ui.viewer.ViewerTarget

/** Which category list to show; null id = Uncategorised. */
data class CategoryKey(val id: String?)

private fun docs(n: Int) = if (n == 1) "1 document" else "$n documents"

@Composable
internal fun categoryTint(colorKey: String) =
    DocVaultTheme.colors.category[CategoryColor.entries.firstOrNull { it.key == colorKey } ?: CategoryColor.Slate]!!

/** Categories (SCR-p35): one tile per category, sub-categories named on their parent, Uncategorised. */
@Composable
fun CategoriesScreen(vm: CategoriesViewModel, onOpen: (CategoryKey) -> Unit, onEdit: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val c = DocVaultTheme.colors
    var creating by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    CategoryMessages(vm, snackbar)
    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 168.dp), // 2 on phones, more on tablets
            contentPadding = PaddingValues(horizontal = DvSpace.pageInset, vertical = DvSpace.s4),
            horizontalArrangement = Arrangement.spacedBy(DvSpace.s3),
            verticalArrangement = Arrangement.spacedBy(DvSpace.s3),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Categories", style = DocVaultTheme.type.display, color = c.textPrimary, modifier = Modifier.weight(1f).semantics { heading() })
                        TextButton(onClick = onEdit) { Text("Edit", style = DocVaultTheme.type.section) }
                    }
                    val top = state.tiles.count { it.depth == 0 }
                    Text(
                        "${docs(state.documentCount)} · $top ${if (top == 1) "category" else "categories"} · a document can be in more than one",
                        style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary,
                    )
                }
            }
            items(state.tiles.filter { it.depth == 0 }, key = { it.category.id }) { tile ->
                val tint = categoryTint(tile.category.colorKey)
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 112.dp)
                        .background(tint.background, RoundedCornerShape(DvRadius.lg))
                        .clickable(role = Role.Button) { onOpen(CategoryKey(tile.category.id)) }
                        .padding(DvSpace.s4)
                        .semantics(mergeDescendants = true) {},
                ) {
                    Icon(DvIcons.Folder, contentDescription = null, tint = tint.content, modifier = Modifier.size(DvSize.icon))
                    Text(tile.category.name, style = DocVaultTheme.type.cardTitle, color = tint.content, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = DvSpace.s2))
                    Text(if (tile.documentCount == 0) "Empty" else docs(tile.documentCount), style = DocVaultTheme.type.meta.tabular(), color = tint.content)
                    if (tile.childNames.isNotEmpty()) {
                        Text(tile.childNames.joinToString(" · "), style = DocVaultTheme.type.meta, color = tint.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 112.dp)
                        .border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.lg))
                        .clickable(role = Role.Button) { creating = true }
                        .padding(DvSpace.s4),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(DvIcons.Add, contentDescription = null, tint = c.brandPrimary)
                    Text("New category", style = DocVaultTheme.type.section, color = c.brandPrimary, modifier = Modifier.padding(top = DvSpace.s2))
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.lg))
                        .border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.lg))
                        .clickable(role = Role.Button) { onOpen(CategoryKey(null)) }
                        .padding(DvSpace.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Uncategorised", style = DocVaultTheme.type.cardTitle, color = c.textPrimary)
                        Text(
                            if (state.uncategorised == 0) "Everything is filed" else "${docs(state.uncategorised)} waiting for a category",
                            style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary,
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    if (creating) NewCategoryDialog(state.tiles.filter { it.depth == 0 }.map { it.category }, onCreate = { name, color, parent -> vm.create(name, color, parent); creating = false }, onDismiss = { creating = false })
}

/** One category's documents (SCR-p37), with an empty state and "might belong here" suggestions. */
@Composable
fun CategoryScreen(vm: CategoriesViewModel, key: CategoryKey, onOpen: (ViewerTarget) -> Unit, onBack: () -> Unit, currentId: String? = null) {
    val state by vm.state.collectAsStateWithLifecycle()
    val c = DocVaultTheme.colors
    val category = state.tiles.firstOrNull { it.category.id == key.id }?.category
    val inside = state.documents.filter { if (key.id == null) it.categoryIds.isEmpty() else key.id in it.categoryIds }
    val mightBelong = if (key.id == null) emptyList() else state.documents.filter {
        it.suggestion?.state == "pending" && it.suggestion.categoryId == key.id && key.id !in it.categoryIds
    }
    val allCategories = state.tiles.map { it.category }
    val cards = buildCards(inside, emptyList(), emptyMap(), emptyMap(), allCategories)
    var moveOf by remember { mutableStateOf<String?>(null) }
    var shareOf by remember { mutableStateOf<CardModel?>(null) }
    shareOf?.let { card -> app.docvault.ui.profile.ShareLinkDialog(card.id, card.title, onDismiss = { shareOf = null }) }
    val title = category?.name ?: "Uncategorised"
    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = DvSpace.s1, vertical = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(DvIcons.Back, contentDescription = "Back", tint = c.textPrimary) }
            Column {
                Text(title, style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                Text(docs(inside.size), style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary)
            }
        }
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(CARD_MIN_WIDTH),
            contentPadding = PaddingValues(horizontal = DvSpace.pageInset, vertical = DvSpace.s2),
            verticalItemSpacing = DvSpace.stackGap,
            horizontalArrangement = Arrangement.spacedBy(DvSpace.stackGap),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (cards.isEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine) {
                    Column(Modifier.padding(vertical = DvSpace.s6)) {
                        Text(if (key.id == null) "Everything is filed" else "Nothing in $title yet", style = DocVaultTheme.type.section, color = c.textPrimary)
                        Text(
                            if (key.id == null) "Every document is in at least one category." else "Move documents you already have here from their card's menu, or add new ones from the Library.",
                            style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(top = DvSpace.s2),
                        )
                    }
                }
            }
            items(cards, key = { it.id }) { card ->
                DocumentCard(card, CardActions(onOpen = { if (it is CardModel.Ready) onOpen(ViewerTarget(it.id)) }, onMove = { moveOf = it.id }, onShare = { shareOf = it }), selected = card.id == currentId)
            }
            if (mightBelong.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine) { Text("Might belong here", style = DocVaultTheme.type.label, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s4)) }
                items(mightBelong, key = { "might-${it.id}" }) { doc ->
                    Row(
                        Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.md)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md)).padding(start = DvSpace.s3),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = DvSpace.s2)) {
                            Text(doc.title, style = DocVaultTheme.type.bodySmall, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                (if (doc.categoryIds.isEmpty()) "Uncategorised" else "Filed elsewhere") + " · suggested from its contents",
                                style = DocVaultTheme.type.meta, color = c.textSecondary,
                            )
                        }
                        DvButton("Add", { vm.addTo(key.id!!, doc.id) }, variant = ButtonVariant.Tertiary, height = DvSize.controlSmall, fullWidth = false)
                    }
                }
            }
        }
    }
    moveOf?.let { id ->
        val doc = state.documents.firstOrNull { it.id == id }
        if (doc != null) {
            MoveToCategorySheet(doc.title, doc.categoryIds.toSet(), allCategories, onSave = { vm.setCategories(id, it); moveOf = null }, onDismiss = { moveOf = null })
        }
    }
}

/** Edit categories (SCR-p36): reorder with arrows, rename, nest one level, merge, delete. */
@Composable
fun ManageCategoriesScreen(vm: CategoriesViewModel, onDone: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val c = DocVaultTheme.colors
    var renaming by remember { mutableStateOf<CategoryDto?>(null) }
    var merging by remember { mutableStateOf<CategoryDto?>(null) }
    var deleting by remember { mutableStateOf<CategoryDto?>(null) }
    var nesting by remember { mutableStateOf<CategoryDto?>(null) }
    var creating by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    // Drag-to-reorder (SCR-p36): the handle moves the row; on release it lands next to the nearest
    // sibling. Touch only — the arrows are the accessible path, so the handle is hidden from TalkBack.
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableStateOf(0f) }
    val centers = remember { mutableStateMapOf<String, Float>() }
    CategoryMessages(vm, snackbar)
    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        LazyColumn(contentPadding = PaddingValues(DvSpace.pageInset), verticalArrangement = Arrangement.spacedBy(DvSpace.s2), modifier = Modifier.fillMaxSize()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Edit categories", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.weight(1f).semantics { heading() })
                    TextButton(onClick = onDone) { Text("Done", style = DocVaultTheme.type.section) }
                }
                Text("Drag the handle to reorder, or use the arrows. Tap a name to rename. Nesting is one level deep.", style = DocVaultTheme.type.meta, color = c.textSecondary)
            }
            items(state.tiles, key = { it.category.id }) { tile ->
                val cat = tile.category
                val siblings = state.tiles.filter { it.category.parentId == cat.parentId }
                val index = siblings.indexOfFirst { it.category.id == cat.id }
                val lifted = dragging == cat.id
                Row(
                    Modifier.fillMaxWidth().padding(start = (tile.depth * 24).dp)
                        .onGloballyPositioned { if (!lifted) centers[cat.id] = it.boundsInRoot().center.y }
                        .zIndex(if (lifted) 1f else 0f)
                        .graphicsLayer { translationY = if (lifted) dragY else 0f; shadowElevation = if (lifted) 8f else 0f; shape = RoundedCornerShape(DvRadius.md) }
                        .background(c.bgSurface, RoundedCornerShape(DvRadius.md)).border(1.dp, if (lifted) c.borderFocus else c.borderDefault, RoundedCornerShape(DvRadius.md)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(DvSize.touchMin).clearAndSetSemantics {}.pointerInput(cat.id) {
                            detectVerticalDragGestures(
                                onDragStart = { dragging = cat.id; dragY = 0f },
                                onVerticalDrag = { change, dy -> change.consume(); dragY += dy },
                                onDragEnd = {
                                    val from = centers[cat.id]
                                    if (from != null) {
                                        val landing = from + dragY
                                        val target = siblings.minByOrNull { kotlin.math.abs((centers[it.category.id] ?: Float.MAX_VALUE) - landing) }
                                        val to = siblings.indexOf(target)
                                        if (to >= 0 && to != index) vm.move(cat.id, to - index)
                                    }
                                    dragging = null; dragY = 0f
                                },
                                onDragCancel = { dragging = null; dragY = 0f },
                            )
                        },
                        contentAlignment = Alignment.Center,
                    ) { Text("⠿", style = DocVaultTheme.type.section, color = c.textSecondary) }
                    Column(Modifier.weight(1f).clickable(onClickLabel = "Rename", role = Role.Button) { renaming = cat }.padding(vertical = DvSpace.s2)) {
                        Text(cat.name, style = DocVaultTheme.type.body, color = c.textPrimary)
                        val parent = state.tiles.firstOrNull { it.category.id == cat.parentId }?.category?.name
                        val meta = listOfNotNull(
                            if (tile.documentCount == 0) "Empty" else tile.documentCount.toString(),
                            parent?.let { "in $it" },
                            tile.childNames.size.takeIf { it > 0 }?.let { if (it == 1) "1 sub-category" else "$it sub-categories" },
                        ).joinToString(" · ")
                        Text(meta, style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary)
                    }
                    IconButton(onClick = { vm.move(cat.id, -1) }, enabled = index > 0, modifier = Modifier.semantics { contentDescription = "Move ${cat.name} up" }) { Text("↑", style = DocVaultTheme.type.section) }
                    IconButton(onClick = { vm.move(cat.id, 1) }, enabled = index < siblings.lastIndex, modifier = Modifier.semantics { contentDescription = "Move ${cat.name} down" }) { Text("↓", style = DocVaultTheme.type.section) }
                    CategoryRowMenu(onNest = { nesting = cat }, onMerge = { merging = cat }, onDelete = { deleting = cat })
                }
            }
            item { DvButton("New category…", { creating = true }, variant = ButtonVariant.Secondary, modifier = Modifier.padding(top = DvSpace.s3)) }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    val all = state.tiles.map { it.category }
    renaming?.let { cat -> NameDialog("Rename category", cat.name, "Rename", onSave = { vm.rename(cat.id, it); renaming = null }, onDismiss = { renaming = null }) }
    merging?.let { cat ->
        PickCategoryDialog(
            "Merge \"${cat.name}\" into…", "Its documents move to the category you pick, and \"${cat.name}\" is removed.",
            all.filter { it.id != cat.id && it.parentId != cat.id }, confirm = "Merge",
            onPick = { vm.merge(cat.id, it.id); merging = null }, onDismiss = { merging = null },
        )
    }
    nesting?.let { cat ->
        val hasChildren = all.any { it.parentId == cat.id }
        PickCategoryDialog(
            "Put \"${cat.name}\" inside…",
            if (hasChildren) "\"${cat.name}\" has sub-categories, so it can't go inside another one (one level only)." else "Or keep it at the top level.",
            if (hasChildren) emptyList() else all.filter { it.parentId == null && it.id != cat.id }, confirm = "Move",
            topLevelOption = cat.parentId != null,
            onPick = { vm.nest(cat.id, it.id); nesting = null },
            onTopLevel = { vm.nest(cat.id, null); nesting = null },
            onDismiss = { nesting = null },
        )
    }
    deleting?.let { cat ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = c.bgSurface,
            title = { Text("Delete \"${cat.name}\"?", style = DocVaultTheme.type.section) },
            text = { Text("Its documents stay in your library; only the category is removed. Sub-categories are removed too — merge it instead to keep them.", style = DocVaultTheme.type.bodySmall) },
            dismissButton = { DvButton(LibraryCopy.CANCEL, { deleting = null }, variant = ButtonVariant.Secondary, fullWidth = false) },
            confirmButton = { DvButton(LibraryCopy.DELETE, { vm.delete(cat.id); deleting = null }, variant = ButtonVariant.Destructive, fullWidth = false) },
        )
    }
    if (creating) NewCategoryDialog(all.filter { it.parentId == null }, onCreate = { name, color, parent -> vm.create(name, color, parent); creating = false }, onDismiss = { creating = false })
}

@Composable
private fun CategoryRowMenu(onNest: () -> Unit, onMerge: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = "More actions" }) { Text("⋯", style = DocVaultTheme.type.section) }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Put inside…") }, onClick = { open = false; onNest() })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Merge into…") }, onClick = { open = false; onMerge() })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Delete…", color = DocVaultTheme.colors.statusError) }, onClick = { open = false; onDelete() })
        }
    }
}

@Composable
private fun CategoryMessages(vm: CategoriesViewModel, snackbar: SnackbarHostState) {
    LaunchedEffect(vm) {
        vm.messages.collect { m ->
            when (m) {
                is LibraryMessage.CategoryRefused -> snackbar.showSnackbar(LibraryCopy.categoryRefused(m.code))
                is LibraryMessage.ActionFailed -> snackbar.showSnackbar("Couldn't update ${m.title}. Try again.")
                else -> Unit
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, confirm: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DocVaultTheme.colors.bgSurface,
        title = { Text(title, style = DocVaultTheme.type.section) },
        text = { DvTextField(value = name, onValueChange = { name = it.take(60) }, label = "Name") },
        dismissButton = { DvButton(LibraryCopy.CANCEL, onDismiss, variant = ButtonVariant.Secondary, fullWidth = false) },
        confirmButton = { DvButton(confirm, { onSave(name.trim()) }, enabled = name.isNotBlank(), fullWidth = false) },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewCategoryDialog(parents: List<CategoryDto>, onCreate: (String, String, String?) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(CategoryColor.Teal) }
    var parent by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DocVaultTheme.colors.bgSurface,
        title = { Text("New category", style = DocVaultTheme.type.section) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
                DvTextField(value = name, onValueChange = { name = it.take(60) }, label = "Name")
                Text("Colour", style = DocVaultTheme.type.label, color = DocVaultTheme.colors.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                    CategoryColor.entries.forEach { cc -> ChoiceChip(cc.key.replaceFirstChar { it.uppercase() }, cc == color, { color = cc }) }
                }
                if (parents.isNotEmpty()) {
                    Text("Inside (optional)", style = DocVaultTheme.type.label, color = DocVaultTheme.colors.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(DvSpace.s2), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                        ChoiceChip("Top level", parent == null, { parent = null })
                        parents.forEach { p -> ChoiceChip(p.name, parent == p.id, { parent = p.id }) }
                    }
                }
            }
        },
        dismissButton = { DvButton(LibraryCopy.CANCEL, onDismiss, variant = ButtonVariant.Secondary, fullWidth = false) },
        confirmButton = { DvButton("Create", { onCreate(name.trim(), color.key, parent) }, enabled = name.isNotBlank(), fullWidth = false) },
    )
}

@Composable
private fun PickCategoryDialog(
    title: String,
    body: String,
    options: List<CategoryDto>,
    confirm: String,
    onPick: (CategoryDto) -> Unit,
    onDismiss: () -> Unit,
    topLevelOption: Boolean = false,
    onTopLevel: () -> Unit = {},
) {
    var picked by remember { mutableStateOf<CategoryDto?>(null) }
    var top by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DocVaultTheme.colors.bgSurface,
        title = { Text(title, style = DocVaultTheme.type.section) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                Text(body, style = DocVaultTheme.type.bodySmall)
                if (topLevelOption) ChoiceChip("Top level", top, { top = true; picked = null })
                options.forEach { o -> ChoiceChip(o.name, picked?.id == o.id, { picked = o; top = false }) }
            }
        },
        dismissButton = { DvButton(LibraryCopy.CANCEL, onDismiss, variant = ButtonVariant.Secondary, fullWidth = false) },
        confirmButton = { DvButton(confirm, { if (top) onTopLevel() else picked?.let(onPick) }, enabled = top || picked != null, fullWidth = false) },
    )
}
