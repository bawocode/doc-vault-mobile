package app.docvault.ui.viewer

import androidx.compose.foundation.Canvas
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
fun ViewerScreen(vm: ViewerViewModel, onBack: () -> Unit, onSimilar: ((documentId: String, title: String) -> Unit)? = null) {
    val state by vm.state.collectAsStateWithLifecycle()
    val find by vm.find.collectAsStateWithLifecycle()
    val liveDoc by vm.doc.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val autoCategorise by vm.autoCategorise.collectAsStateWithLifecycle()
    var summaryOpen by remember { mutableStateOf(false) }
    var categoriseOpen by remember { mutableStateOf(false) }
    var jumpTo by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(autoCategorise) { if (autoCategorise) { categoriseOpen = true; vm.categoriseShown() } }
    val c = DocVaultTheme.colors
    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        val doc = when (val s = state) {
            is ViewerState.Loading -> s.doc
            is ViewerState.Ready -> s.doc
            is ViewerState.NotOnPhone -> s.doc
            is ViewerState.Unsupported -> s.doc
            is ViewerState.Failed -> s.doc
        }
        ViewerHeader(doc, findAvailable = (state as? ViewerState.Ready)?.layout != null, onBack = onBack, onFind = vm::openFind)
        if (find.open) FindBar(find, vm::findQuery, vm::previousMatch, vm::nextMatch, vm::closeFind)
        else if (vm.target.origin != ViewerTarget.Origin.Library) OriginBar(vm.target, onBack)
        Box(Modifier.weight(1f)) {
            when (val s = state) {
                is ViewerState.Loading -> LoadingState(s)
                is ViewerState.Ready -> Pages(s, vm.target, find, jumpTo, onSummary = { summaryOpen = true }.takeIf { liveDoc != null })
                is ViewerState.NotOnPhone -> NotOnPhoneState(s.doc, onRetry = { vm.retry() })
                is ViewerState.Unsupported -> UnsupportedState(s.doc)
                is ViewerState.Failed -> Message(
                    "Couldn't open this document",
                    if (s.code == "DOCUMENT_NOT_FOUND") "It may have been deleted." else "Check your connection and try again.",
                ) { DvButton("Try again", { vm.retry() }, fullWidth = false) }
            }
        }
    }
    val d = liveDoc
    if (summaryOpen && d != null) {
        SummarySheet(
            d, onOpenPage = { jumpTo = it; summaryOpen = false }, onSave = vm::edit, onAddTag = vm::addTag, onRemoveTag = vm::removeTag,
            onDismiss = { summaryOpen = false },
            onSimilar = onSimilar?.let { open -> { summaryOpen = false; open(d.id, d.title) } },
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
private fun ViewerHeader(doc: DocumentDto?, findAvailable: Boolean, onBack: () -> Unit, onFind: () -> Unit) {
    val c = DocVaultTheme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = DvSpace.s1, vertical = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(DvIcons.Back, contentDescription = "Back", tint = c.textPrimary) }
        Column(Modifier.weight(1f)) {
            Text(doc?.title ?: "", style = DocVaultTheme.type.section, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            doc?.let {
                val meta = listOfNotNull(LibraryCopy.kindName(it.fileType), it.pageCount?.let(LibraryCopy::pages)).joinToString(" · ")
                Text(meta, style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary)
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
private fun Pages(s: ViewerState.Ready, target: ViewerTarget, find: FindState, jumpTo: Int?, onSummary: (() -> Unit)?) {
    val c = DocVaultTheme.colors
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val pageCount = s.pageCount.coerceAtLeast(1)
    // Open at the target page (VIEW-1); follow the active find match.
    LaunchedEffect(Unit) { list.scrollToItem((target.page - 1).coerceIn(0, pageCount - 1)) }
    LaunchedEffect(find.current) { find.current?.let { list.animateScrollToItem(it.page - 1) } }
    LaunchedEffect(jumpTo) { jumpTo?.let { list.animateScrollToItem((it - 1).coerceIn(0, pageCount - 1)) } }
    var sliderValue by remember { mutableFloatStateOf((target.page - 1).toFloat()) }
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged().collect { sliderValue = it.toFloat() }
    }
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val widthPx = with(LocalDensity.current) { (maxWidth - DvSpace.s3 * 2).roundToPx() }.coerceIn(320, 1600)
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
                items(pageCount, key = { it }) { index ->
                    val layoutPage = s.layout?.page(index + 1)
                    val highlights = buildList {
                        if (layoutPage != null) {
                            if (target.range != null && target.page == index + 1) {
                                HighlightResolver.resolve(layoutPage, target.range.first, target.range.last + 1).forEach { add(it to false) }
                            }
                            find.matches.filter { it.page == index + 1 }.forEach { m ->
                                HighlightResolver.resolve(layoutPage, m.start, m.end).forEach { add(it to (m == find.current)) }
                            }
                        }
                    }
                    PageView(s.renderer, index, layoutPage, widthPx, highlights, Modifier.padding(horizontal = DvSpace.s3))
                }
            }
        }
        // Footer: "Page 7 of 12" + slider to jump (SCR-p22).
        Column(Modifier.fillMaxWidth().background(c.bgSurface).navigationBarsPadding().padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Page ${sliderValue.roundToInt() + 1} of $pageCount",
                style = DocVaultTheme.type.meta.tabular(),
                color = c.textSecondary,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Page ${sliderValue.roundToInt() + 1} of $pageCount" },
            )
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
) {
    val c = DocVaultTheme.colors
    val bitmap by produceState<ImageBitmap?>(null, renderer, index, widthPx) { value = renderer.render(index, widthPx) }
    val aspect = bitmap?.let { it.width.toFloat() / it.height } ?: layout?.aspect?.toFloat() ?: 0.707f
    Box(
        modifier.fillMaxWidth().aspectRatio(aspect).background(androidx.compose.ui.graphics.Color.White)
            .border(1.dp, c.borderDefault)
            .semantics { contentDescription = "Page ${index + 1}" },
    ) {
        bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
            ?: CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.dp, color = c.brandPrimary)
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

