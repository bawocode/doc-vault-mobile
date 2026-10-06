package app.docvault.ui.ask

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.data.ask.AskSuggestionDto
import app.docvault.data.ask.ConversationDto
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.ui.components.BannerTone
import app.docvault.ui.components.DvBanner
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.viewer.ViewerTarget

/** Ask home (SCR-p28). */
@Composable
fun AskHomeScreen(vm: AskHomeViewModel, onOpenConversation: (AskHomeViewModel.Opened) -> Unit, onSearch: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    val documents by vm.documents.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    LaunchedEffect(vm) { vm.opened.collect(onOpenConversation) }
    AskHomeContent(state, documents, categories, vm::setScope, vm::ask, vm::open, onSearch)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AskHomeContent(
    state: AskHomeState,
    documents: List<DocumentDto>,
    categories: List<CategoryDto>,
    onScope: (AskScope) -> Unit,
    onAsk: (String) -> Unit,
    onOpen: (ConversationDto) -> Unit,
    onSearch: () -> Unit = {},
) {
    val c = DocVaultTheme.colors
    var picker by remember { mutableStateOf<String?>(null) }
    var input by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(c.bgCanvas).imePadding()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = DvSpace.pageInset, end = DvSpace.pageInset, top = DvSpace.s5, bottom = DvSpace.s5),
            verticalArrangement = Arrangement.spacedBy(DvSpace.s3),
        ) {
            item { Text(AskCopy.TITLE, style = DocVaultTheme.type.display, color = c.textPrimary, modifier = Modifier.semantics { heading() }) }
            item {
                ScopeControl(state.scope, onAll = { onScope(AskScope.All) }, onCategory = { picker = "category" }, onDocument = { picker = "document" })
                val scopeText = when (val s = state.scope) {
                    AskScope.All -> null
                    is AskScope.Category -> "${s.category.name} · ${s.category.documentCount} documents"
                    is AskScope.Document -> s.document.title
                }
                scopeText?.let { Text("Scope: $it", style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s2)) }
            }
            if (state.offline) {
                // Connection required (p43): a calm state, with saved answers below — never an error.
                item { ConnectionRequired(onSearch) }
                if (state.saved.isNotEmpty()) {
                    item { SectionLabel(AskCopy.SAVED) }
                    items(state.saved, key = { "saved-${it.conversation.id}" }) { s ->
                        RecentRow(s.conversation, "${scopeShort(s.conversation.scope, categories, documents)} · ${AskCopy.citations(s.citations)}") { onOpen(s.conversation) }
                    }
                }
            }
            if (!state.offline) item { Text(AskCopy.intro(documents.size), style = DocVaultTheme.type.bodySmall, color = c.textBody) }
            if (!state.offline && state.suggestions.isNotEmpty()) {
                item { SectionLabel(AskCopy.TRY_ASKING) }
                items(state.suggestions, key = { "s-${it.text}" }) { s -> SuggestionRow(s) { onAsk(s.text) } }
            }
            if (!state.offline && state.recent.isNotEmpty()) {
                item { SectionLabel(AskCopy.RECENT) }
                items(state.recent, key = { it.id }) { conv -> RecentRow(conv, scopeShort(conv.scope, categories, documents)) { onOpen(conv) } }
            }
            state.error?.let { item { DvBanner("Couldn't start.", it, BannerTone.Error) } }
        }
        QuestionBar(input, { input = it }, AskCopy.PLACEHOLDER, enabled = !state.starting && !state.offline) {
            onAsk(input)
            input = ""
        }
    }
    when (picker) {
        "category" -> PickerSheet("Ask about one category", categories.map { it.id to "${it.name} · ${it.documentCount}" }, onDismiss = { picker = null }) { id ->
            categories.firstOrNull { it.id == id }?.let { onScope(AskScope.Category(it)) }
            picker = null
        }
        "document" -> PickerSheet("Ask about one document", documents.map { it.id to it.title }, onDismiss = { picker = null }) { id ->
            documents.firstOrNull { it.id == id }?.let { onScope(AskScope.Document(it)) }
            picker = null
        }
    }
}

@Composable
private fun ConnectionRequired(onSearch: () -> Unit) {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxWidth().background(c.infoTint.background, RoundedCornerShape(DvRadius.lg)).padding(DvSpace.s4),
        verticalArrangement = Arrangement.spacedBy(DvSpace.s2),
    ) {
        Text(AskCopy.CONNECTION_REQUIRED, style = DocVaultTheme.type.cardTitle, color = c.infoTint.content, modifier = Modifier.semantics { heading() })
        Text(AskCopy.CONNECTION_REQUIRED_BODY, style = DocVaultTheme.type.bodySmall, color = c.infoTint.content)
        DvButton(AskCopy.SEARCH_INSTEAD, onSearch, variant = ButtonVariant.Secondary)
    }
}

/** Segmented control: All documents · Category · One document (DS segmented, roving focus). */
@Composable
private fun ScopeControl(scope: AskScope, onAll: () -> Unit, onCategory: () -> Unit, onDocument: () -> Unit) {
    val c = DocVaultTheme.colors
    val options = listOf(
        Triple("All documents", scope is AskScope.All, onAll),
        Triple("Category", scope is AskScope.Category, onCategory),
        Triple("One document", scope is AskScope.Document, onDocument),
    )
    // Three across stops fitting above 1.5× text (labels clip or break mid-word): stack them instead.
    val stacked = LocalDensity.current.fontScale > 1.5f
    val segment = @Composable { mod: Modifier, label: String, selected: Boolean, onClick: () -> Unit ->
        Box(
            mod.heightIn(min = 40.dp)
                .background(if (selected) c.bgSurface else Color.Transparent, RoundedCornerShape(DvRadius.sm))
                .clickable(role = Role.Tab, onClick = onClick)
                .semantics { this.selected = selected },
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = DocVaultTheme.type.label, color = if (selected) c.textPrimary else c.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = DvSpace.s1, vertical = DvSpace.s1))
        }
    }
    val container = Modifier.fillMaxWidth().background(c.bgSubtle, RoundedCornerShape(DvRadius.md)).padding(3.dp)
    if (stacked) Column(container) { options.forEach { (l, sel, on) -> segment(Modifier.fillMaxWidth(), l, sel, on) } }
    else Row(container) { options.forEach { (l, sel, on) -> segment(Modifier.weight(1f), l, sel, on) } }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = DocVaultTheme.type.label, color = DocVaultTheme.colors.textSecondary, modifier = Modifier.padding(top = DvSpace.s3).semantics { heading() })
}

@Composable
private fun SuggestionRow(s: AskSuggestionDto, onClick: () -> Unit) {
    val c = DocVaultTheme.colors
    Text(
        s.text, style = DocVaultTheme.type.body, color = c.brandPressed,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .background(c.brandTint, RoundedCornerShape(DvRadius.md)).clickable(role = Role.Button, onClick = onClick).padding(DvSpace.s3),
    )
}

@Composable
private fun RecentRow(conv: ConversationDto, scope: String, onClick: () -> Unit) {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.md)).border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.md))
            .clickable(role = Role.Button, onClick = onClick).padding(DvSpace.s3),
    ) {
        Text(conv.title ?: "Untitled conversation", style = DocVaultTheme.type.cardTitle, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("$scope · ${conv.updatedAt.take(10)}", style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1))
    }
}

@Composable
fun QuestionBar(value: String, onValue: (String) -> Unit, placeholder: String, enabled: Boolean, onSend: () -> Unit) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().background(c.bgSurface).padding(horizontal = DvSpace.s3, vertical = DvSpace.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextField(
            value = value,
            onValueChange = { if (it.length <= 2000) onValue(it) },
            placeholder = { Text(placeholder) },
            enabled = enabled,
            maxLines = 4,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (value.isNotBlank()) onSend() }),
            shape = RoundedCornerShape(DvRadius.md),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = c.bgCanvas, unfocusedContainerColor = c.bgCanvas, disabledContainerColor = c.bgCanvas,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSend, enabled = enabled && value.isNotBlank(), modifier = Modifier.padding(start = DvSpace.s1)) {
            Icon(DvIcons.Send, contentDescription = "Send question", tint = if (enabled && value.isNotBlank()) c.brandPrimary else c.textSecondary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerSheet(title: String, items: List<Pair<String, String>>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val c = DocVaultTheme.colors
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.bgSurface) {
        LazyColumn(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6)) {
            item { Text(title, style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(bottom = DvSpace.s2).semantics { heading() }) }
            items(items, key = { it.first }) { (id, label) ->
                Text(
                    label, style = DocVaultTheme.type.body, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onPick(id) }.padding(vertical = DvSpace.s3),
                )
            }
        }
    }
}

/** A conversation (SCR-p29–31). */
@Composable
fun ConversationScreen(
    vm: ConversationViewModel,
    documents: List<DocumentDto>,
    categories: List<CategoryDto>,
    onOpen: (ViewerTarget) -> Unit,
    onAskAll: (String) -> Unit,
    onBack: () -> Unit,
    onGoDeeper: ((messageId: String) -> Unit)? = null,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    ConversationContent(state, documents, categories, vm::ask, vm::retry, vm::keepPartial, vm::feedback, onOpen, onAskAll, onBack, onGoDeeper)
}

@Composable
fun ConversationContent(
    state: ConversationState,
    documents: List<DocumentDto>,
    categories: List<CategoryDto>,
    onAsk: (String) -> Unit,
    onRetry: () -> Unit,
    onKeepPartial: () -> Unit,
    onFeedback: (Turn, String) -> Unit,
    onOpen: (ViewerTarget) -> Unit,
    onAskAll: (String) -> Unit,
    onBack: () -> Unit,
    onGoDeeper: ((messageId: String) -> Unit)? = null,
) {
    val c = DocVaultTheme.colors
    // Saved with the back-stack entry: returning from a citation restores the scroll position.
    val list = rememberLazyListState()
    var input by rememberSaveable { mutableStateOf("") }
    var passagesFor by remember { mutableStateOf<Turn?>(null) }
    val titles = remember(documents) { documents.associate { it.id to it.title } }
    LaunchedEffect(state.turns.size) { if (state.turns.isNotEmpty()) list.animateScrollToItem(state.turns.size - 1) }
    Column(Modifier.fillMaxSize().background(c.bgCanvas).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = DvSpace.s1, end = DvSpace.pageInset, top = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(DvIcons.Back, contentDescription = "Back", tint = c.textPrimary) }
            Column(Modifier.weight(1f)) {
                Text(AskCopy.TITLE, style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                Text("Scope: ${scopeLabel(state.scope, categories, documents)}", style = DocVaultTheme.type.meta, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (state.offline) DvBanner("Offline.", AskCopy.OFFLINE, BannerTone.Info, Modifier.padding(horizontal = DvSpace.pageInset, vertical = DvSpace.s2))
        if (state.notFound) Text(AskCopy.CONVERSATION_GONE, style = DocVaultTheme.type.body, color = c.textBody, modifier = Modifier.padding(DvSpace.pageInset))
        LazyColumn(
            Modifier.weight(1f),
            state = list,
            contentPadding = PaddingValues(start = DvSpace.pageInset, end = DvSpace.pageInset, top = DvSpace.s3, bottom = DvSpace.s5),
            verticalArrangement = Arrangement.spacedBy(DvSpace.s5),
        ) {
            itemsIndexed(state.turns, key = { _, t -> t.clientMessageId }) { i, turn ->
                Column(verticalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        Text(
                            turn.question, style = DocVaultTheme.type.body, color = c.textPrimary,
                            modifier = Modifier.widthIn(max = 320.dp).background(c.brandTint, RoundedCornerShape(DvRadius.lg)).padding(DvSpace.s3),
                        )
                    }
                    AnswerBlock(
                        answer = turn.answer,
                        scopeName = scopeName(state.scope, categories, documents),
                        isLast = i == state.turns.lastIndex,
                        connectionLost = state.connectionLost,
                        feedback = turn.feedback,
                        onOpen = onOpen,
                        onPassages = { passagesFor = turn },
                        onRetry = onRetry,
                        onKeepPartial = onKeepPartial,
                        onSearchAll = if (state.scope.type != "all") ({ onAskAll(turn.question) }) else null,
                        onFeedback = { onFeedback(turn, it) },
                        onGoDeeper = turn.answer.messageId?.takeIf { onGoDeeper != null && i == state.turns.lastIndex }?.let { id -> { onGoDeeper!!(id) } },
                    )
                }
            }
        }
        QuestionBar(input, { input = it }, AskCopy.FOLLOW_UP, enabled = !state.answering && !state.loading && !state.notFound) {
            onAsk(input)
            input = ""
        }
    }
    passagesFor?.let { turn -> PassagesSheet(turn.answer, titles, onOpen = { passagesFor = null; onOpen(it) }, onDismiss = { passagesFor = null }) }
}
