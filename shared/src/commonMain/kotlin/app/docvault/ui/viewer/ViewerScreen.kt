package app.docvault.ui.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import app.docvault.ui.adaptive.AdaptiveInfo
import app.docvault.ui.adaptive.rememberAdaptiveInfo
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.docvault.data.highlights.HighlightColor
import app.docvault.data.highlights.HighlightDto
import app.docvault.data.viewer.PageSelection
import app.docvault.data.viewer.TextSelection
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.data.documents.DocumentDto
import app.docvault.data.viewer.HighlightResolver
import app.docvault.data.viewer.LayoutPage
import app.docvault.data.viewer.NormRect
import app.docvault.platform.PdfDocumentRenderer
import app.docvault.ui.components.BannerTone
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvBanner
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.library.CategoriseSheet
import app.docvault.ui.library.LibraryCopy
import androidx.compose.runtime.mutableStateOf
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.theme.tabular
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Viewer (SCR-p22–25): one vertical scroll of pages with highlight overlays (ADR-0003). Opens at the
 * target page with the passage highlighted and scrolled into view; find in document; page slider.
 */
@Composable
fun ViewerScreen(
    vm: ViewerViewModel,
    onBack: () -> Unit,
    onSimilar: ((documentId: String, title: String) -> Unit)? = null,
    /** The detail pane of a list-detail layout (tablets): the pane's width, not the window's, decides the side panel. */
    paneWidthDp: Float? = null,
    /** Details actions: Search with a party's name; open another document (the previous version). */
    onSearch: ((String) -> Unit)? = null,
    onOpenDocument: ((ViewerTarget) -> Unit)? = null,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val find by vm.find.collectAsStateWithLifecycle()
    val liveDoc by vm.doc.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val autoCategorise by vm.autoCategorise.collectAsStateWithLifecycle()
    val highlights by vm.highlights.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val lastColor by vm.lastColor.collectAsStateWithLifecycle()
    val zoom by vm.zoom.collectAsStateWithLifecycle()
    var tapped by remember { mutableStateOf<HighlightDto?>(null) }
    var noteFor by remember { mutableStateOf<NoteTarget?>(null) }
    var listOpen by remember { mutableStateOf(false) }
    // Large screens and foldables: Highlights & notes and the Summary live in a collapsible side pane
    // (Material 3 supporting pane); phones keep the sheets.
    val window = rememberAdaptiveInfo()
    val adaptive = paneWidthDp?.let { AdaptiveInfo(it, window.heightDp) } ?: window
    val placement = PanelPlacement.of(adaptive)
    val paneMode = placement != PanelPlacement.Sheet && state is ViewerState.Ready
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    var panelTab by rememberSaveable { mutableStateOf(PanelTab.Notes) }
    var panelHighlightId by rememberSaveable { mutableStateOf<String?>(null) }
    fun openPanel(tab: PanelTab, highlightId: String? = null) { panelTab = tab; panelHighlightId = highlightId; panelOpen = true }
    var bodyTop by remember { mutableFloatStateOf(0f) }
    @Suppress("DEPRECATION") val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var summaryOpen by remember { mutableStateOf(false) }
    var categoriseOpen by remember { mutableStateOf(false) }
    var jumpTo by remember { mutableStateOf<Int?>(null) }
    /** A brief item's source passage, highlighted until another is chosen. */
    var passage by remember { mutableStateOf<Passage?>(null) }
    var detailsOpen by remember { mutableStateOf(false) }
    LaunchedEffect(autoCategorise) { if (autoCategorise) { categoriseOpen = true; vm.categoriseShown() } }
    val c = DocVaultTheme.colors
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        val doc = when (val s = state) {
            is ViewerState.Loading -> s.doc
            is ViewerState.Ready -> s.doc
            is ViewerState.NotOnPhone -> s.doc
            is ViewerState.Unsupported -> s.doc
            is ViewerState.Failed -> s.doc
            is ViewerState.NotUploadedYet -> s.doc
        }
        val ready = state as? ViewerState.Ready
        ViewerHeader(
            liveDoc ?: doc, findAvailable = ready?.layout != null, onBack = onBack, onFind = vm::openFind, inPane = paneWidthDp != null,
            onFavourite = { vm.toggleFavourite(); Unit }.takeIf { liveDoc != null },
            highlightCount = highlights.size,
            onHighlights = {
                if (!paneMode) listOpen = true
                else if (panelOpen && panelTab == PanelTab.Notes) panelOpen = false
                else openPanel(PanelTab.Notes)
            }.takeIf { ready?.layout != null },
            panelOpen = paneMode && panelOpen,
        )
        val shown = ready?.doc
        if (shown != null && shown.status != "ready") LocalCopyStrip(uploaded = shown.status != "uploading")
        if (find.open) FindBar(find, vm::findQuery, vm::previousMatch, vm::nextMatch, vm::closeFind)
        else if (vm.target.origin != ViewerTarget.Origin.Library) OriginBar(vm.target, onBack)
        val pages: @Composable () -> Unit = {
                when (val s = state) {
                    is ViewerState.Loading -> LoadingState(s)
                    is ViewerState.Ready -> Pages(
                        s, vm.target, find, jumpTo, passage = passage, onSummary = { if (paneMode) openPanel(PanelTab.Summary) else summaryOpen = true }.takeIf { liveDoc != null },
                        userHighlights = highlights, selection = selection, onSelect = vm::select, onHighlightTap = { if (paneMode) openPanel(PanelTab.Notes, it.id) else tapped = it },
                        zoom = zoom, onZoomBy = vm::zoomBy, onZoomStep = vm::zoomStep, onPageSeen = { vm.pageSeen(it) },
                        selectionBar = {
                            SelectionBar(
                                lastColor,
                                onColor = { vm.highlightSelection(it) },
                                onNote = { vm.selectedText()?.let { t -> noteFor = NoteTarget.New(t) } },
                                onCopy = { vm.selectedText()?.let { t -> clipboard.setText(androidx.compose.ui.text.AnnotatedString(t)) }; vm.select(null) },
                                onCancel = { vm.select(null) },
                            )
                        },
                    )
                    is ViewerState.NotOnPhone -> NotOnPhoneState(s.doc, onRetry = { vm.retry() })
                is ViewerState.NotUploadedYet -> Message(
                    "This Word file opens once it's uploaded",
                    "It's saved on your phone and uploads as soon as you're online. PDFs can be read straight away.",
                ) {}
                    is ViewerState.Unsupported -> UnsupportedState(s.doc)
                    is ViewerState.Failed -> Message(
                        "Couldn't open this document",
                        if (s.code == "DOCUMENT_NOT_FOUND") "It may have been deleted." else "Check your connection and try again.",
                    ) { DvButton("Try again", { vm.retry() }, fullWidth = false) }
                }
        }
        val pane: @Composable (Modifier) -> Unit = { m ->
            ViewerPanel(panelTab, onTab = { panelTab = it; panelHighlightId = null }, onCollapse = { panelOpen = false }, modifier = m) {
                when (panelTab) {
                    PanelTab.Notes -> {
                        val sel = highlights.firstOrNull { it.id == panelHighlightId }
                        NotesPanelContent(
                            highlights, sel,
                            onOpen = { jumpTo = it.page; panelHighlightId = it.id },
                            onBackToList = { panelHighlightId = null },
                            onColor = { c2 -> sel?.let { vm.recolor(it, c2) } },
                            onEditNote = { sel?.let { noteFor = NoteTarget.Existing(it) } },
                            onDelete = { sel?.let { vm.deleteHighlight(it) }; panelHighlightId = null },
                        )
                    }
                    PanelTab.Summary -> liveDoc?.let { d ->
                        SummarySheet(
                            d, onOpenPage = { jumpTo = it }, onSave = vm::edit, onAddTag = vm::addTag, onRemoveTag = vm::removeTag,
                            onDismiss = { panelOpen = false },
                            onSimilar = onSimilar?.let { open -> { open(d.id, d.title) } },
                            inPanel = true,
                            onOpenPassage = { passage = it; jumpTo = it.page },
                            onDetails = { panelTab = PanelTab.Details },
                        )
                    }
                    PanelTab.Details -> liveDoc?.let { d ->
                        DetailsContent(
                            d, onOpenPassage = { passage = it; jumpTo = it.page },
                            onCopy = { t -> clipboard.setText(androidx.compose.ui.text.AnnotatedString(t)) },
                            inPanel = true,
                            onSearch = onSearch,
                            onOpenDocument = onOpenDocument?.let { open -> { id, p -> open(p.target(id)) } },
                        )
                    }
                }
            }
        }
        val showPane = paneMode && panelOpen
        Box(Modifier.weight(1f).onGloballyPositioned { bodyTop = with(density) { it.positionInWindow().y.toDp().value } }) {
            when (val p = if (paneMode) placement else PanelPlacement.Sheet) {
                PanelPlacement.Sheet -> pages()
                is PanelPlacement.Side -> Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { pages() }
                    AnimatedVisibility(
                        showPane,
                        enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                        exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
                    ) { pane(Modifier.width(p.widthDp.dp).fillMaxHeight()) }
                }
                // Book posture: never put content across the fold; the pane takes the far half.
                is PanelPlacement.BesideFold -> Row(Modifier.fillMaxSize()) {
                    Box(if (showPane) Modifier.width(p.pagesWidthDp.dp).fillMaxHeight() else Modifier.weight(1f).fillMaxHeight()) { pages() }
                    if (showPane) {
                        Spacer(Modifier.weight(1f))
                        pane(Modifier.width(p.panelWidthDp.dp).fillMaxHeight())
                    }
                }
                // Tabletop: the pages above the fold, the pane on the lower half.
                is PanelPlacement.BelowFold -> Column(Modifier.fillMaxSize()) {
                    val above = (p.pagesHeightDp - bodyTop).coerceAtLeast(160f)
                    Box(if (showPane) Modifier.fillMaxWidth().height(above.dp) else Modifier.fillMaxWidth().weight(1f)) { pages() }
                    if (showPane) pane(Modifier.fillMaxWidth().weight(1f).padding(top = ((adaptive.fold?.let { it.endDp - it.startDp } ?: 0f)).dp))
                }
            }
        }
    }
    tapped?.let { h ->
        // Follow edits made from the sheet (colour) without closing it.
        val live = highlights.firstOrNull { it.id == h.id } ?: h
        HighlightSheet(
            live,
            onColor = { vm.recolor(live, it) },
            onEditNote = { tapped = null; noteFor = NoteTarget.Existing(live) },
            onDelete = { vm.deleteHighlight(live); tapped = null },
            onDismiss = { tapped = null },
        )
    }
    noteFor?.let { t ->
        when (t) {
            is NoteTarget.New -> NoteDialog(t.text, null, onSave = { vm.highlightSelection(lastColor, it); noteFor = null }, onDismiss = { noteFor = null })
            is NoteTarget.Existing -> NoteDialog(t.h.text, t.h.note, onSave = { vm.setNote(t.h, it); noteFor = null }, onDismiss = { noteFor = null })
        }
    }
    if (listOpen) HighlightsListSheet(highlights, onOpen = { jumpTo = it.page; listOpen = false }, onDismiss = { listOpen = false })
    val d = liveDoc
    if (summaryOpen && d != null) {
        SummarySheet(
            d, onOpenPage = { jumpTo = it; summaryOpen = false }, onSave = vm::edit, onAddTag = vm::addTag, onRemoveTag = vm::removeTag,
            onDismiss = { summaryOpen = false },
            onSimilar = onSimilar?.let { open -> { summaryOpen = false; open(d.id, d.title) } },
            onOpenPassage = { passage = it; jumpTo = it.page; summaryOpen = false },
            onDetails = { summaryOpen = false; detailsOpen = true },
        )
    }
    if (detailsOpen && d != null) {
        DetailsSheet(
            d,
            onOpenPassage = { passage = it; jumpTo = it.page; detailsOpen = false },
            onCopy = { t -> clipboard.setText(androidx.compose.ui.text.AnnotatedString(t)) },
            onDismiss = { detailsOpen = false },
            onSearch = onSearch?.let { go -> { q -> detailsOpen = false; go(q) } },
            onOpenDocument = onOpenDocument?.let { open -> { id, p -> detailsOpen = false; open(p.target(id)) } },
        )
    }
    if (categoriseOpen && d != null && d.suggestion?.state == "pending") {
        CategoriseSheet(
            d, categories,
            onAccept = { vm.resolveSuggestion("accept"); categoriseOpen = false },
            onChange = { cats, keep -> vm.resolveSuggestion("change", cats, keep); categoriseOpen = false },
            onSkip = { vm.resolveSuggestion("skip"); categoriseOpen = false },
            onDismiss = { categoriseOpen = false },
        )
    }
}

@Composable
private fun ViewerHeader(
    doc: DocumentDto?,
    findAvailable: Boolean,
    onBack: () -> Unit,
    onFind: () -> Unit,
    onFavourite: (() -> Unit)? = null,
    highlightCount: Int = 0,
    onHighlights: (() -> Unit)? = null,
    /** The side pane is showing Highlights & notes (large screens): the button reads as a toggle. */
    panelOpen: Boolean = false,
    /** In a list-detail pane: "Close" instead of "Back". */
    inPane: Boolean = false,
) {
    val c = DocVaultTheme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = DvSpace.s1, vertical = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            if (inPane) Icon(DvIcons.Close, contentDescription = "Close document", tint = c.textPrimary)
            else Icon(DvIcons.Back, contentDescription = "Back", tint = c.textPrimary)
        }
        Column(Modifier.weight(1f)) {
            Text(doc?.title ?: "", style = DocVaultTheme.type.section, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            doc?.let {
                val meta = listOfNotNull(LibraryCopy.kindName(it.fileType), it.pageCount?.let(LibraryCopy::pages)).joinToString(" · ")
                Text(meta, style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary)
            }
        }
        onFavourite?.let { toggle ->
            val fav = doc?.favouritedAt != null
            IconButton(onClick = toggle) {
                Icon(
                    if (fav) DvIcons.StarFilled else DvIcons.Star,
                    contentDescription = if (fav) "Remove from favourites" else "Add to favourites",
                    tint = if (fav) c.statusWarning else c.textPrimary,
                )
            }
        }
        onHighlights?.let { open ->
            IconButton(onClick = open) {
                Box {
                    Icon(
                        DvIcons.Highlights,
                        contentDescription = if (panelOpen) "Hide highlights and notes" else "Highlights and notes, $highlightCount",
                        tint = if (panelOpen) c.brandPrimary else c.textPrimary,
                    )
                    if (highlightCount > 0) {
                        Text(
                            "$highlightCount", style = DocVaultTheme.type.meta, color = c.textOnBrand,
                            modifier = Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-6).dp)
                                .background(c.brandPrimary, RoundedCornerShape(DvRadius.pill)).padding(horizontal = 4.dp)
                                .clearAndSetSemantics {},
                        )
                    }
                }
            }
        }
        if (findAvailable) IconButton(onClick = onFind) { Icon(DvIcons.Search, contentDescription = "Find in document", tint = c.textPrimary) }
    }
}

@Composable
private fun OriginBar(target: ViewerTarget, onBack: () -> Unit) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.brandTint).padding(start = DvSpace.pageInset, end = DvSpace.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fromAsk = target.origin == ViewerTarget.Origin.Ask
        val label = listOfNotNull(if (fromAsk) "Cited in your answer" else "Search result", "page ${target.page}", target.heading).joinToString(" · ")
        Text(label, style = DocVaultTheme.type.meta, color = c.brandPressed, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(onClick = onBack) { Text(if (fromAsk) "Back to answer" else "Back to results", style = DocVaultTheme.type.label, color = c.brandPrimary) }
    }
}

@Composable
private fun FindBar(find: FindState, onQuery: (String) -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onDone: () -> Unit) {
    val c = DocVaultTheme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().background(c.bgSurface).padding(horizontal = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
        TextField(
            value = find.query,
            onValueChange = onQuery,
            placeholder = { Text("Find in document") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onNext() }),
            colors = TextFieldDefaults.colors(focusedContainerColor = c.bgSurface, unfocusedContainerColor = c.bgSurface),
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        val count = if (find.matches.isEmpty()) (if (find.query.isBlank()) "" else "0 / 0") else "${find.index + 1} / ${find.matches.size}"
        Text(count, style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary, modifier = Modifier.padding(horizontal = DvSpace.s2))
        TextButton(onClick = onPrev, enabled = find.matches.isNotEmpty()) { Text("‹", style = DocVaultTheme.type.section) }
        TextButton(onClick = onNext, enabled = find.matches.isNotEmpty()) { Text("›", style = DocVaultTheme.type.section) }
        TextButton(onClick = onDone) { Text("Done", style = DocVaultTheme.type.label) }
    }
}

@Composable
private fun Pages(
    s: ViewerState.Ready,
    target: ViewerTarget,
    find: FindState,
    jumpTo: Int?,
    passage: Passage? = null,
    onSummary: (() -> Unit)?,
    userHighlights: List<HighlightDto> = emptyList(),
    selection: PageSelection? = null,
    onSelect: (PageSelection?) -> Unit = {},
    onHighlightTap: (HighlightDto) -> Unit = {},
    zoom: Float = 1f,
    onZoomBy: (Float) -> Unit = {},
    onZoomStep: (Boolean) -> Unit = {},
    selectionBar: @Composable () -> Unit = {},
    onPageSeen: (Int) -> Unit = {},
) {
    val c = DocVaultTheme.colors
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val pageCount = s.pageCount.coerceAtLeast(1)
    // Open at the target page (VIEW-1), or where you stopped reading; follow the active find match.
    LaunchedEffect(Unit) { list.scrollToItem((s.startPage - 1).coerceIn(0, pageCount - 1)) }
    LaunchedEffect(find.current) { find.current?.let { list.animateScrollToItem(it.page - 1) } }
    LaunchedEffect(jumpTo) { jumpTo?.let { list.animateScrollToItem((it - 1).coerceIn(0, pageCount - 1)) } }
    var sliderValue by remember { mutableFloatStateOf((s.startPage - 1).toFloat()) }
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged().collect { sliderValue = it.toFloat(); onPageSeen(it + 1) }
    }
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f).pinchToZoom(onZoomBy)) {
            // Zoom widens the pages (bigger text) and scrolls sideways; pages re-render sharper, capped
            // so a zoomed page stays a sensible bitmap size.
            val pageWidth = maxWidth * zoom
            val widthPx = with(LocalDensity.current) { (pageWidth - DvSpace.s3 * 2).roundToPx() }.coerceIn(320, MAX_RENDER_PX)
            val sideways = rememberScrollState()
            Box(Modifier.fillMaxSize().horizontalScroll(sideways, enabled = zoom > 1.01f)) {
            LazyColumn(state = list, modifier = Modifier.width(pageWidth).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
                items(pageCount, key = { it }) { index ->
                    val layoutPage = s.layout?.page(index + 1)
                    val highlights = buildList {
                        if (layoutPage != null) {
                            if (target.range != null && target.page == index + 1) {
                                HighlightResolver.resolve(layoutPage, target.range.first, target.range.last + 1).forEach { add(it to false) }
                            }
                            if (passage != null && passage.page == index + 1) {
                                HighlightResolver.resolve(layoutPage, passage.start, passage.end).forEach { add(it to true) }
                            }
                            find.matches.filter { it.page == index + 1 }.forEach { m ->
                                HighlightResolver.resolve(layoutPage, m.start, m.end).forEach { add(it to (m == find.current)) }
                            }
                        }
                    }
                    val mine = userHighlights.filter { it.page == index + 1 }
                    val inks = if (layoutPage == null) emptyList() else mine.flatMap { h ->
                        HighlightResolver.resolve(layoutPage, h.startOffset, h.endOffset).map { it to HighlightColor.of(h.color).fill() }
                    }
                    val selected = if (layoutPage != null && selection?.page == index + 1) HighlightResolver.resolve(layoutPage, selection.start, selection.end) else emptyList()
                    PageView(
                        s.renderer, index, layoutPage, widthPx, highlights, Modifier.padding(horizontal = DvSpace.s3),
                        inks = inks, selected = selected,
                        onSelect = onSelect,
                        onTapAt = { x, y ->
                            val hit = layoutPage?.let { p -> TextSelection.hit(p, mine.map { Triple(it.page, it.startOffset, it.endOffset) }, x, y) }
                            when {
                                hit != null -> { onSelect(null); onHighlightTap(mine[hit]) }
                                else -> onSelect(null)
                            }
                        },
                    )
                }
            }
            }
        }
        if (selection != null) selectionBar()
        // Footer: "Page 7 of 12" + slider to jump (SCR-p22).
        Column(Modifier.fillMaxWidth().background(c.bgSurface).navigationBarsPadding().padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Page ${sliderValue.roundToInt() + 1} of $pageCount",
                style = DocVaultTheme.type.meta.tabular(),
                color = c.textSecondary,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Page ${sliderValue.roundToInt() + 1} of $pageCount" },
            )
            // Text size: zoom the page (pinch works too).
            TextButton(onClick = { onZoomStep(false) }, enabled = zoom > 1.01f, modifier = Modifier.semantics { contentDescription = "Smaller text" }) {
                Text("A−", style = DocVaultTheme.type.label)
            }
            Text(
                "${(zoom * 100).roundToInt()}%", style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary,
                modifier = Modifier.semantics { contentDescription = "Zoom ${(zoom * 100).roundToInt()} percent" },
            )
            TextButton(onClick = { onZoomStep(true) }, enabled = zoom < ViewerViewModel.MAX_ZOOM - 0.01f, modifier = Modifier.semantics { contentDescription = "Larger text" }) {
                Text("A+", style = DocVaultTheme.type.section)
            }
            onSummary?.let { TextButton(onClick = it) { Text("Summary", style = DocVaultTheme.type.label) } }
            }
            if (pageCount > 1) {
                Slider(
                    value = sliderValue,
                    onValueChange = { sliderValue = it },
                    onValueChangeFinished = { scope.launch { list.scrollToItem(sliderValue.roundToInt()) } },
                    valueRange = 0f..(pageCount - 1).toFloat(),
                    colors = SliderDefaults.colors(thumbColor = c.brandPrimary, activeTrackColor = c.brandPrimary, inactiveTrackColor = c.bgSubtle),
                )
            }
        }
    }
}

@Composable
private fun PageView(
    renderer: PdfDocumentRenderer,
    index: Int,
    layout: LayoutPage?,
    widthPx: Int,
    highlights: List<Pair<NormRect, Boolean>>,
    modifier: Modifier = Modifier,
    inks: List<Pair<NormRect, androidx.compose.ui.graphics.Color>> = emptyList(),
    selected: List<NormRect> = emptyList(),
    onSelect: (PageSelection?) -> Unit = {},
    onTapAt: (x: Float, y: Float) -> Unit = { _, _ -> },
) {
    val c = DocVaultTheme.colors
    val haptics = LocalHapticFeedback.current
    // The gesture handlers outlive recompositions (keyed on the layout): always call the latest callbacks.
    val tapAt by rememberUpdatedState(onTapAt)
    val select by rememberUpdatedState(onSelect)
    val bitmap by produceState<ImageBitmap?>(null, renderer, index, widthPx) { value = renderer.render(index, widthPx) }
    val aspect = bitmap?.let { it.width.toFloat() / it.height } ?: layout?.aspect?.toFloat() ?: 0.707f
    Box(
        modifier.fillMaxWidth().aspectRatio(aspect).background(androidx.compose.ui.graphics.Color.White)
            .border(1.dp, c.borderDefault)
            .semantics { contentDescription = "Page ${index + 1}" }
            // Tap: open a highlight, or clear the selection.
            .pointerInput(layout) { detectTapGestures(onLongPress = {}) { o -> tapAt(o.x / size.width, o.y / size.height) } }
            // Press and hold on a word to select it; keep holding and drag to select more (whole words).
            .then(
                if (layout == null || layout.words.isEmpty()) Modifier
                else Modifier.pointerInput(layout) {
                    var anchor = -1
                    var pos = Offset.Zero
                    detectDragGesturesAfterLongPress(
                        onDragStart = { o ->
                            pos = o
                            val w = TextSelection.wordAt(layout, o.x / size.width, o.y / size.height)
                            anchor = w ?: -1
                            if (w != null) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                select(TextSelection.between(layout, w, w))
                            }
                        },
                        onDrag = { change, by ->
                            if (anchor < 0) return@detectDragGesturesAfterLongPress
                            change.consume()
                            pos += by
                            TextSelection.wordAt(layout, pos.x / size.width, pos.y / size.height, slop = 0.08f)?.let { select(TextSelection.between(layout, anchor, it)) }
                        },
                    )
                },
            ),
    ) {
        bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
            ?: CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.dp, color = c.brandPrimary)
        if (inks.isNotEmpty() || selected.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize()) {
                for ((r, ink) in inks) {
                    drawRect(ink, Offset(r.left * size.width, r.top * size.height), Size(r.width * size.width, r.height * size.height), blendMode = BlendMode.Multiply)
                }
                // The selection being made: brand blue, see-through.
                for (r in selected) {
                    drawRect(c.brandPrimary.copy(alpha = 0.28f), Offset(r.left * size.width, r.top * size.height), Size(r.width * size.width, r.height * size.height))
                }
            }
        }
        if (highlights.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize()) {
                // Multiply keeps the page's text visible through the highlight (DS-1 highlight/passage).
                for ((r, active) in highlights) {
                    drawRect(
                        color = if (active) c.highlightPassageActive else c.highlightPassage,
                        topLeft = Offset(r.left * size.width, r.top * size.height),
                        size = Size(r.width * size.width, r.height * size.height),
                        blendMode = BlendMode.Multiply,
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingState(s: ViewerState.Loading) {
    val c = DocVaultTheme.colors
    Column(Modifier.fillMaxSize().padding(DvSpace.pageInset), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        val pages = s.doc?.pageCount
        val size = s.total ?: s.doc?.sizeBytes
        Text(
            listOfNotNull(pages?.let { "Opening page 1 of $it" } ?: "Opening", size?.let { LibraryCopy.size(it) }).joinToString(" · "),
            style = DocVaultTheme.type.bodySmall.tabular(), color = c.textBody,
        )
        val fraction = s.total?.takeIf { it > 0 }?.let { (s.bytes.toFloat() / it).coerceIn(0f, 1f) }
        if (fraction != null) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.padding(top = DvSpace.s3).fillMaxWidth(0.6f), color = c.brandPrimary, trackColor = c.bgSubtle, drawStopIndicator = {})
        } else {
            LinearProgressIndicator(modifier = Modifier.padding(top = DvSpace.s3).fillMaxWidth(0.6f), color = c.brandPrimary, trackColor = c.bgSubtle)
        }
    }
}

@Composable
private fun NotOnPhoneState(doc: DocumentDto, onRetry: () -> Unit) {
    val c = DocVaultTheme.colors
    Column(Modifier.fillMaxSize().padding(DvSpace.pageInset), verticalArrangement = Arrangement.spacedBy(DvSpace.s4)) {
        DvBanner(
            "This file isn't on your phone yet.",
            "You're offline and this document hasn't been opened in the last 30 days, so only its card is saved here. It will open when you're back online.",
            BannerTone.Info,
        )
        doc.summary?.let {
            Text("What the card already knows", style = DocVaultTheme.type.label, color = c.textSecondary)
            Text(it, style = DocVaultTheme.type.body, color = c.textBody)
        }
        DvButton("Try again", onRetry, variant = ButtonVariant.Secondary, fullWidth = false)
    }
}

@Composable
private fun UnsupportedState(doc: DocumentDto) {
    Message(
        "We can't show this file type yet",
        "DocVault reads PDF and Word (.docx) files. This file is kept safely, but it has no summary and won't appear in answers. Export it as a PDF and add it again to make it searchable.",
    ) {}
}

@Composable
private fun Message(title: String, body: String, action: @Composable () -> Unit) {
    val c = DocVaultTheme.colors
    Column(Modifier.fillMaxSize().padding(DvSpace.pageInset), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).background(c.brandTint, RoundedCornerShape(DvRadius.md)), contentAlignment = Alignment.Center) {
            Icon(DvIcons.Document, contentDescription = null, tint = c.brandPrimary)
        }
        Text(title, style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s4))
        Text(body, style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(top = DvSpace.s2, bottom = DvSpace.s4).heightIn(min = 0.dp))
        action()
    }
}

/** Above this the page bitmap is just scaled: about 2,200 px wide keeps a page near 20 MB. */
private const val MAX_RENDER_PX = 2200

/** The note being written: for a new highlight from the selection, or an existing one. */
private sealed interface NoteTarget {
    data class New(val text: String) : NoteTarget
    data class Existing(val h: HighlightDto) : NoteTarget
}

/**
 * Two-finger pinch changes the zoom. Watches the Initial pass and only consumes when two fingers are
 * down, so one-finger scrolling, taps and press-and-hold selection are untouched.
 */
private fun Modifier.pinchToZoom(onZoomBy: (Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                val z = event.calculateZoom()
                if (z != 1f) {
                    onZoomBy(z)
                    event.changes.forEach { it.consume() }
                }
            }
        } while (event.changes.any { it.pressed })
    }
}

/** Reading the phone's own copy before the server has processed it. */
@Composable
private fun LocalCopyStrip(uploaded: Boolean) {
    val c = DocVaultTheme.colors
    Text(
        if (uploaded) "Still being read · highlights, notes and find arrive when it's ready"
        else "Not uploaded yet · uploads when you're online; highlights and notes come after",
        style = DocVaultTheme.type.meta, color = c.infoTint.content,
        modifier = Modifier.fillMaxWidth().background(c.infoTint.background).padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2),
    )
}

/** A passage in another document as a viewer target ("Compare" → the previous version). */
internal fun Passage?.target(documentId: String) =
    ViewerTarget(documentId, page = this?.page ?: 1, range = this?.let { it.start until it.end })
