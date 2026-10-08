package app.docvault.ui.library

import app.docvault.platform.fileDropTarget
import app.docvault.ui.adaptive.CARD_MIN_WIDTH
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.LibraryMessage
import app.docvault.data.documents.UploadOutcome
import app.docvault.platform.rememberDocumentPicker
import app.docvault.ui.components.BannerTone
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvBanner
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.theme.tabular
import app.docvault.ui.viewer.ViewerTarget
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.launch
import app.docvault.data.documents.UploadWait
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Library (SCR-p17/p20): the live feed of cards, the Add flow, Select mode and delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(onSearch: () -> Unit = {}, onOpen: (ViewerTarget) -> Unit = {}, onQueue: () -> Unit = {}, onNotes: () -> Unit = {}, currentId: String? = null) {
    val vm = koinViewModel<LibraryViewModel>()
    val picker = koinViewModel<AddPickerViewModel>()
    val state by vm.state.collectAsStateWithLifecycle()
    val pickState by picker.state.collectAsStateWithLifecycle()
    val categories by picker.categories.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val importer = koinViewModel<ImportViewModel>()
    val importState by importer.state.collectAsStateWithLifecycle()
    val folders by importer.folders.collectAsStateWithLifecycle()
    val pickFolder = app.docvault.platform.rememberFolderPicker { f -> f?.let(importer::addFolder) }
    val wholePhone = rememberWholePhoneSetup(importer)
    var scanSetup by remember { mutableStateOf(false) }
    // "New documents found" notification tapped: look again and show the list.
    val reviewLink by app.docvault.data.notify.AppLinks.importReview.collectAsStateWithLifecycle()
    LaunchedEffect(reviewLink) { if (reviewLink) { app.docvault.data.notify.AppLinks.importReviewShown(); importer.scan() } }
    LaunchedEffect(importState.nothingNew) {
        if (importState.nothingNew) { snackbar.showSnackbar("No new documents in your folders"); importer.messageShown() }
    }
    val scope = rememberCoroutineScope()

    var addSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<List<CardModel>?>(null) }
    var detailOf by remember { mutableStateOf<CardModel.Processing?>(null) }
    var reviewOf by remember { mutableStateOf<DocumentDto?>(null) }
    var moveOf by remember { mutableStateOf<DocumentDto?>(null) }
    var moveSelected by remember { mutableStateOf<Set<String>?>(null) }
    val allCategories by vm.categories.collectAsStateWithLifecycle()
    var refreshing by remember { mutableStateOf(false) }
    val launchPicker = rememberDocumentPicker { picked -> if (picked.isNotEmpty()) picker.add(picked) }
    val launchPhotos = app.docvault.platform.rememberPhotoPicker { picked -> if (picked.isNotEmpty()) picker.add(picked) }
    val launchScan = app.docvault.platform.rememberDocumentScanner { scanned -> if (scanned.isNotEmpty()) picker.add(scanned) }
    // After the first upload, ask once to show "documents ready" notifications (Android 13+ prompt).
    val offline = koinInject<app.docvault.data.offline.OfflineStore>()
    val devices = koinInject<app.docvault.data.notify.DeviceSync>()
    val askNotifications = app.docvault.platform.rememberNotificationPermission { scope.launch { devices.sync() } }
    // Files shared from other apps (Stage 9) open the Add-Picker, as if picked here.
    val shared by app.docvault.data.documents.IncomingShares.pending.collectAsStateWithLifecycle()
    LaunchedEffect(shared) { if (shared.isNotEmpty()) picker.add(app.docvault.data.documents.IncomingShares.take()) }

    LaunchedEffect(vm) {
        vm.messages.collect { m ->
            when (m) {
                is LibraryMessage.Deleted -> snackbar.showSnackbar("\"${m.title}\" deleted")
                is LibraryMessage.DeleteFailed -> snackbar.showSnackbar("Couldn't delete \"${m.title}\". Check your connection and try again.", duration = SnackbarDuration.Long)
                is LibraryMessage.ActionFailed -> snackbar.showSnackbar("Couldn't update \"${m.title}\". Try again.")
                is LibraryMessage.CategoryRefused -> snackbar.showSnackbar(LibraryCopy.categoryRefused(m.code))
                is LibraryMessage.Upload -> when (val o = m.outcome) {
                    is UploadOutcome.Duplicate -> snackbar.showSnackbar("\"${o.title}\" is already in your library")
                    is UploadOutcome.Failed -> snackbar.showSnackbar("Couldn't upload \"${o.title}\"", duration = SnackbarDuration.Long)
                }
            }
        }
    }

    var shareOf by remember { mutableStateOf<CardModel?>(null) }
    shareOf?.let { card -> app.docvault.ui.profile.ShareLinkDialog(card.id, card.title, onDismiss = { shareOf = null }) }
    val actions = CardActions(
        onOpen = { card ->
            when (card) {
                is CardModel.Processing -> detailOf = card
                is CardModel.Ready -> onOpen(ViewerTarget(card.id))
                // Readable before it's uploaded or processed: the phone's own copy opens (offline too).
                is CardModel.Uploading -> onOpen(ViewerTarget(card.id))
                else -> Unit
            }
        },
        onDelete = { card -> confirmDelete = listOf(card) },
        onPause = vm::pause,
        onResume = vm::resume,
        onRetry = vm::retry,
        onKeepFile = vm::keepFileOnly,
        onReview = { card -> scope.launch { reviewOf = vm.document(card.id) } },
        onMove = { card -> scope.launch { moveOf = vm.document(card.id) } },
        onShare = { card -> shareOf = card },
        onFavourite = { card, fav -> vm.setFavourite(card.id, fav) },
        onDropOnCategory = { card, categoryId ->
            scope.launch {
                val before = vm.document(card.id)?.categoryIds ?: return@launch
                if (before == listOf(categoryId)) return@launch
                val name = allCategories.firstOrNull { it.id == categoryId }?.name ?: "the category"
                vm.setCategories(card.id, listOf(categoryId)) // a move, like "Move to category…" with one pick
                val undo = snackbar.showSnackbar("Moved \"${card.title}\" to $name", actionLabel = "Undo", duration = SnackbarDuration.Long)
                if (undo == SnackbarResult.ActionPerformed) vm.setCategories(card.id, before)
            }
        },
    )
    val c = DocVaultTheme.colors
    val drag = remember { CardDragState() }
    var origin by remember { mutableStateOf(Offset.Zero) }

    run {
        var dropHover by remember { mutableStateOf(false) }
        Box(
            Modifier.fillMaxSize().background(c.bgCanvas).onGloballyPositioned { origin = it.positionInRoot() }
                // Tablets / split screen: drag files in from another app.
                .fileDropTarget(onHover = { dropHover = it }) { files -> picker.add(files) },
        ) {
            Column(Modifier.fillMaxSize()) {
                Header(
                    state,
                    onSelect = vm::startSelecting,
                    onCancel = vm::stopSelecting,
                    onDelete = { confirmDelete = state.cards.filter { it.id in state.selected } },
                    onMove = { moveSelected = state.selected },
                )
                if (!state.selecting && state.cards.isNotEmpty()) SearchBar(onSearch)
                if (!state.selecting) app.docvault.ui.research.NotesEntry(onNotes)
                if (!state.selecting && (state.cards.isNotEmpty() || !state.view.isDefault)) SortAndFilters(state.view, vm::setView)
                if (!state.selecting && state.view.isDefault && state.recent.isNotEmpty()) {
                    ContinueReadingRow(state.recent) { r -> onOpen(ViewerTarget(r.id, page = r.page ?: 1)) }
                }
                // Offline is a calm mode, not an error (DS-3 / OFF-4).
                if (state.offline) {
                    DvBanner("You're offline.", LibraryCopy.offlineBanner(state.waitingUploads), BannerTone.Info, Modifier.padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2))
                } else state.backOnline?.let { (sending, total) ->
                    DvBanner("Back online.", LibraryCopy.backOnline(sending, total), BannerTone.Success, Modifier.padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2))
                }
                if (state.waitingUploads > 0 && state.waitingFor != null) {
                    WaitingRow(LibraryCopy.waitingRow(state.waitingUploads, state.waitingFor == UploadWait.WiFi), onQueue)
                }
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = {
                        refreshing = true
                        importer.scan(quiet = true) // pull down also looks in your folders
                        scope.launch {
                            runCatching { vm.refresh() }
                            kotlinx.coroutines.delay(600)
                            refreshing = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    if (state.loaded && state.cards.isEmpty() && !state.view.isDefault) {
                        NoMatches(onClear = { vm.setView(state.view.copy(filters = emptySet())) })
                    } else if (state.loaded && state.cards.isEmpty()) {
                        EmptyLibrary(onAdd = { addSheet = true })
                    } else {
                        // One column on phones; cards reflow into 2–3 columns on tablets and foldables.
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Adaptive(CARD_MIN_WIDTH),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = DvSpace.pageInset, end = DvSpace.pageInset, top = DvSpace.s2, bottom = 96.dp),
                            verticalItemSpacing = DvSpace.stackGap,
                            horizontalArrangement = Arrangement.spacedBy(DvSpace.stackGap),
                        ) {
                            items(state.cards, key = { it.id }) { card ->
                                DocumentCard(card, actions, selecting = state.selecting, selected = card.id in state.selected || card.id == currentId, onToggle = vm::toggle, drag = drag)
                            }
                        }
                    }
                }
            }
            DropTray(drag, allCategories, Modifier.align(Alignment.BottomCenter))
            DragGhost(drag, origin)
            if (!state.selecting && !drag.moving) {
                FloatingActionButton(
                    onClick = { addSheet = true },
                    containerColor = c.brandPrimary,
                    contentColor = c.textOnBrand,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(DvSpace.s5).size(DvSize.fab),
                ) { Icon(DvIcons.Add, contentDescription = LibraryCopy.ADD) }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = DvSpace.s4))
            if (dropHover) DropOverlay()
        }
    }

    if (addSheet) {
        AddSheet(
            onDismiss = { addSheet = false },
            onChooseFiles = { addSheet = false; launchPicker() },
            onPhotos = launchPhotos?.let { launch -> { addSheet = false; launch() } },
            onScan = launchScan?.let { launch -> { addSheet = false; launch() } },
            onFindOnPhone = (pickFolder ?: wholePhone)?.let { { addSheet = false; if (folders.isEmpty()) scanSetup = true else importer.scan() } },
            folderCount = folders.size,
        )
    }
    if (scanSetup) {
        ScanSetupSheet(
            onWholePhone = wholePhone?.let { go -> { scanSetup = false; go() } },
            onFolder = pickFolder?.let { go -> { scanSetup = false; go() } },
            onDismiss = { scanSetup = false },
        )
    }
    importState.found?.let { files ->
        ImportReviewSheet(
            files, importState.unreachable,
            onAdd = { picked -> scope.launch { picker.add(importer.accept(picked)) } },
            onLater = importer::later,
        )
    }
    if (pickState.items.isNotEmpty()) {
        Dialog(onDismissRequest = picker::cancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            AddPickerScreen(
                state = pickState,
                categories = categories,
                onAddMore = launchPicker,
                onRemove = picker::remove,
                onCategory = picker::chooseCategory,
                onConfirm = {
                    val uploads = pickState.uploads
                    val links = pickState.links
                    scope.launch {
                        picker.confirm()
                        if (offline.setting("notifications_asked") == null) {
                            offline.putSetting("notifications_asked", "1")
                            askNotifications()
                        }
                        val text = listOfNotNull(
                            uploads.takeIf { it > 0 }?.let { "$it uploading" },
                            links.takeIf { it > 0 }?.let { "$it linked" },
                        ).joinToString(", ") + ". Keep browsing."
                        snackbar.showSnackbar(text)
                    }
                },
                onCancel = picker::cancel,
            )
        }
    }
    confirmDelete?.let { targets ->
        DeleteDialog(targets, onCancel = { confirmDelete = null }, onConfirm = {
            confirmDelete = null
            vm.delete(targets.map { it.id })
        })
    }
    reviewOf?.let { doc ->
        CategoriseSheet(
            doc, allCategories,
            onAccept = { vm.resolveSuggestion(doc.id, "accept"); reviewOf = null },
            onChange = { cats, keep -> vm.resolveSuggestion(doc.id, "change", cats, keep); reviewOf = null },
            onSkip = { vm.resolveSuggestion(doc.id, "skip"); reviewOf = null },
            onDismiss = { reviewOf = null },
        )
    }
    moveOf?.let { doc ->
        MoveToCategorySheet(doc.title, doc.categoryIds.toSet(), allCategories, onSave = { vm.setCategories(doc.id, it); moveOf = null }, onDismiss = { moveOf = null })
    }
    moveSelected?.let { ids ->
        MoveToCategorySheet(LibraryCopy.count(ids.size), emptySet(), allCategories, onSave = { vm.addToCategories(ids, it); moveSelected = null }, onDismiss = { moveSelected = null })
    }
    detailOf?.let { card ->
        ProcessingDetailSheet(card, load = vm::detail, onDismiss = { detailOf = null }, onOpen = { detailOf = null; onOpen(ViewerTarget(card.id)) })
    }
}

@Composable
private fun Header(state: LibraryState, onSelect: () -> Unit, onCancel: () -> Unit, onDelete: () -> Unit, onMove: () -> Unit) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = DvSpace.pageInset, end = DvSpace.s2, top = DvSpace.s6, bottom = DvSpace.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (state.selecting) "${state.selected.size} selected" else LibraryCopy.TITLE,
                style = DocVaultTheme.type.display,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            if (!state.selecting && state.cards.isNotEmpty()) {
                Text(LibraryCopy.count(state.cards.size), style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary)
            }
        }
        when {
            state.selecting -> {
                TextButton(onClick = onCancel) { Text(LibraryCopy.CANCEL, style = DocVaultTheme.type.section) }
                TextButton(onClick = onMove, enabled = state.selected.isNotEmpty()) { Text("Move", style = DocVaultTheme.type.section) }
                TextButton(onClick = onDelete, enabled = state.selected.isNotEmpty()) {
                    Text(LibraryCopy.DELETE, style = DocVaultTheme.type.section, color = if (state.selected.isNotEmpty()) c.statusError else c.textSecondary)
                }
            }
            state.cards.isNotEmpty() -> TextButton(onClick = onSelect) { Text(LibraryCopy.SELECT, style = DocVaultTheme.type.section) }
        }
    }
}

/** "2 uploads waiting for connection" (SCR-p11): opens the Waiting to upload screen. */
@Composable
private fun WaitingRow(text: String, onClick: () -> Unit) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s1)
            .background(c.bgSurface, RoundedCornerShape(DvRadius.md)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md))
            .clickable(onClickLabel = "View queue", role = Role.Button, onClick = onClick)
            .heightIn(min = DvSize.touchMin).padding(horizontal = DvSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.weight(1f))
        Text("View", style = DocVaultTheme.type.label, color = c.brandPrimary)
    }
}

/** Search entry (SCR-p17): looks like a field, opens the Search screen. */
@Composable
private fun SearchBar(onClick: () -> Unit) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2)
            .heightIn(min = DvSize.control)
            .background(c.bgSurface, RoundedCornerShape(DvRadius.md))
            .border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md))
            .clickable(onClickLabel = "Search", role = Role.Button, onClick = onClick)
            .padding(horizontal = DvSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(DvIcons.Search, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(DvSize.icon))
        Text("Search your documents", style = DocVaultTheme.type.body, color = c.textSecondary, modifier = Modifier.padding(start = DvSpace.s2))
    }
}

@Composable
private fun EmptyLibrary(onAdd: () -> Unit) {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxSize().padding(horizontal = DvSpace.pageInset),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp).background(c.brandTint, RoundedCornerShape(DvRadius.md)), contentAlignment = Alignment.Center) {
            Icon(DvIcons.Library, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(DvSize.iconNav))
        }
        Text(LibraryCopy.EMPTY_TITLE, style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s4))
        Text(LibraryCopy.EMPTY_BODY, style = DocVaultTheme.type.body, color = c.textBody, modifier = Modifier.padding(top = DvSpace.s2))
        DvButton(LibraryCopy.EMPTY_ACTION, onAdd, modifier = Modifier.padding(top = DvSpace.s5), fullWidth = false)
    }
}

/** Destructive confirmation (DS-3): name the thing, list the consequences, Cancel is the safe default. */
@Composable
private fun DeleteDialog(targets: List<CardModel>, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val c = DocVaultTheme.colors
    val one = targets.singleOrNull()
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = c.bgSurface,
        title = { Text(one?.let { LibraryCopy.deleteTitle(it.title) } ?: LibraryCopy.deleteManyTitle(targets.size), style = DocVaultTheme.type.section, color = c.textPrimary) },
        text = { Text(if (one != null) LibraryCopy.DELETE_BODY else LibraryCopy.DELETE_MANY_BODY, style = DocVaultTheme.type.bodySmall, color = c.textBody) },
        dismissButton = { DvButton(LibraryCopy.CANCEL, onCancel, variant = ButtonVariant.Secondary, fullWidth = false) },
        confirmButton = { DvButton(LibraryCopy.DELETE, onConfirm, variant = ButtonVariant.Destructive, fullWidth = false) },
    )
}

/** Shown while files are dragged over the Library from another app. */
@Composable
private fun DropOverlay() {
    val c = DocVaultTheme.colors
    Box(
        Modifier.fillMaxSize().padding(DvSpace.s4)
            .background(c.brandTint.copy(alpha = 0.92f), RoundedCornerShape(DvRadius.lg))
            .border(2.dp, c.brandPrimary, RoundedCornerShape(DvRadius.lg)),
        contentAlignment = Alignment.Center,
    ) {
        Text("Drop to add to DocVault", style = DocVaultTheme.type.title1, color = c.brandPressed)
    }
}
