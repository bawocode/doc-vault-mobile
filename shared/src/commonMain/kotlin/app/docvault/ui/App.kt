package app.docvault.ui

import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import app.docvault.ui.adaptive.ReadableWidth
import app.docvault.ui.adaptive.rememberAdaptiveInfo
import app.docvault.ui.components.AdaptiveNavigationRail
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.data.auth.AuthRepository
import app.docvault.data.auth.AuthState
import app.docvault.ui.auth.AuthFlow
import app.docvault.data.documents.LibraryController
import app.docvault.ui.library.LibraryScreen
import app.docvault.ui.library.OfflineQueueScreen
import app.docvault.ui.library.ProvideThumbnails
import app.docvault.data.documents.Thumbnails
import app.docvault.ui.search.SearchScreen
import app.docvault.ui.categories.CategoriesScreen
import app.docvault.ui.categories.CategoryKey
import app.docvault.ui.categories.CategoryScreen
import app.docvault.ui.categories.ManageCategoriesScreen
import app.docvault.ui.search.SearchViewModel
import app.docvault.ui.viewer.ViewerScreen
import app.docvault.ui.viewer.ViewerTarget
import app.docvault.ui.viewer.ViewerViewModel
import androidx.navigation.toRoute
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.docvault.data.privacy.AppLock
import app.docvault.data.privacy.LockState
import app.docvault.ui.profile.AccountClosedScreen
import app.docvault.ui.profile.DeleteAllScreen
import app.docvault.ui.profile.ExportScreen
import app.docvault.ui.profile.LockScreen
import app.docvault.ui.profile.PrivacyScreen
import app.docvault.ui.profile.ProfileScreen
import app.docvault.ui.profile.SharedLinksScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.LifecycleEventObserver
import org.koin.compose.koinInject
import app.docvault.ui.components.AdaptiveNavigationBar
import app.docvault.ui.components.NavItem
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import kotlinx.serialization.Serializable
import app.docvault.data.ask.AskApi
import app.docvault.data.ask.ScopeDto
import app.docvault.data.documents.LibraryStore
import app.docvault.ui.ask.AskHomeScreen
import app.docvault.ui.ask.ConversationScreen
import app.docvault.ui.ask.ConversationViewModel
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

// Four fixed destinations (ARCH p.8, BRIEF "do not change"). Type-safe routes.
@Serializable data object LibraryRoute
@Serializable data object CategoriesRoute
@Serializable data object AskRoute
@Serializable data object ProfileRoute
/** query: start with this search ("with Brightway" from Details). */
@Serializable data class SearchRoute(val query: String? = null)
@Serializable data class CategoryRoute(val categoryId: String? = null)
@Serializable data object ManageCategoriesRoute
@Serializable data object OfflineQueueRoute
@Serializable data object PrivacyRoute
@Serializable data object ExportRoute
@Serializable data object SharedLinksRoute
@Serializable data object DeleteAllRoute
@Serializable data object NotificationsRoute
@Serializable data class ResearchRoute(val researchId: String)
@Serializable data object NotesRoute
@Serializable data class SimilarRoute(val documentId: String, val title: String)
@Serializable data object SignInMethodsRoute
@Serializable data object FavouritesRoute
@Serializable data object FoldersRoute
@Serializable data object RemindersRoute
/** A conversation; `question` is asked on arrival when the conversation is new. */
@Serializable data class ConversationRoute(val conversationId: String, val question: String? = null)
/** Viewer target as nav arguments; `start`/`end` < 0 = no highlight. */
@Serializable data class ViewerRoute(
    val documentId: String,
    val page: Int = 1,
    val start: Int = -1,
    val end: Int = -1,
    val origin: String = ViewerTarget.Origin.Library.name,
    val heading: String? = null,
) {
    fun target() = ViewerTarget(
        documentId, page, if (start >= 0 && end > start) start until end else null,
        ViewerTarget.Origin.entries.firstOrNull { it.name == origin } ?: ViewerTarget.Origin.Library, heading,
    )
}

fun ViewerTarget.route() = ViewerRoute(
    documentId, page, range?.first ?: -1, range?.let { it.last + 1 } ?: -1, origin.name, heading,
)

private val tabs = listOf(
    NavItem("Library", DvIcons.Library, DvIcons.LibraryFilled) to LibraryRoute,
    NavItem("Favourites", DvIcons.Star, DvIcons.StarFilled) to FavouritesRoute,
    NavItem("Categories", DvIcons.Categories, DvIcons.CategoriesFilled) to CategoriesRoute,
    NavItem("Ask", DvIcons.Ask, DvIcons.AskFilled) to AskRoute,
    NavItem("Profile", DvIcons.Profile, DvIcons.ProfileFilled) to ProfileRoute,
)

@Composable
fun App() {
    DocVaultTheme {
        val auth = koinInject<AuthRepository>()
        val state by auth.state.collectAsStateWithLifecycle()
        val closed by auth.closed.collectAsStateWithLifecycle()
        when (state) {
            AuthState.SignedOut -> closed?.let { AccountClosedScreen(it, onDone = auth::dismissClosed) } ?: ReadableWidth { AuthFlow() }
            is AuthState.SignedIn -> LockGate { MainShell() }
        }
    }
}

/** App lock (AUTH-9): nothing of the library composes until the phone's own check passes. */
@Composable
private fun LockGate(content: @Composable () -> Unit) {
    val lock = koinInject<AppLock>()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> lock.onBackground()
                Lifecycle.Event.ON_START -> lock.onForeground()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val state by lock.state.collectAsStateWithLifecycle()
    when (state) {
        LockState.Loading -> Box(Modifier.fillMaxSize().background(DocVaultTheme.colors.bgCanvas))
        LockState.Locked -> LockScreen(onUnlocked = lock::unlock)
        LockState.Open -> content()
    }
}

@Composable
private fun MainShell() {
    // Sync, live events and uploads run while the app is visible (foreground uploads, Stage 2).
    val library = koinInject<LibraryController>()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { library.runForeground() }
    }
    // This phone's push token on the server (Stage 9): on start, when it rotates, and after a permission change.
    val devices = koinInject<app.docvault.data.notify.DeviceSync>()
    val push = koinInject<app.docvault.platform.PushTokens>()
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { devices.sync() }
    }
    LaunchedEffect(push) { push.refreshed.collect { devices.sync() } }
    val thumbnails = koinInject<Thumbnails>()
    // Card thumbnails anywhere in the shell (Library, Search) come from one cache.
    ProvideThumbnails({ card -> thumbnails.load(card.id, card.thumbnailVersion) }) { Shell() }
}

@Composable
private fun Shell() {
    Box(Modifier) {
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val dest = entry?.destination
        // A category's page and the manage screen belong to the Categories tab.
        val selected = if (dest?.hasRoute(CategoryRoute::class) == true || dest?.hasRoute(ManageCategoriesRoute::class) == true) 2
        else if (dest?.hasRoute(ConversationRoute::class) == true) 3
        else if (dest?.let { d -> listOf(PrivacyRoute::class, ExportRoute::class, SharedLinksRoute::class, NotificationsRoute::class, SignInMethodsRoute::class, FoldersRoute::class, RemindersRoute::class).any { d.hasRoute(it) } } == true) 4
        else tabs.indexOfFirst { (_, route) -> dest?.hasRoute(route::class) == true }.coerceAtLeast(0)
        // Search and the viewer are full-screen tasks: no tab bar (SCR-p13, p22).
        val fullScreen = entry?.destination?.let {
            it.hasRoute(SearchRoute::class) || it.hasRoute(ViewerRoute::class) || it.hasRoute(ConversationRoute::class) ||
                it.hasRoute(ResearchRoute::class) || it.hasRoute(SimilarRoute::class) ||
                it.hasRoute(OfflineQueueRoute::class) || it.hasRoute(DeleteAllRoute::class)
        } == true
        // Material 3 adaptive navigation: a bottom bar on phones, a rail on tablets, unfolded foldables
        // and landscape.
        val rail = !rememberAdaptiveInfo().compact
        val goToTab: (Int) -> Unit = { index ->
            nav.navigate(tabs[index].second) {
                // Standard tab behaviour: one copy per tab, state restored on return.
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        Scaffold(
            containerColor = DocVaultTheme.colors.bgCanvas,
            bottomBar = { if (!fullScreen && !rail) AdaptiveNavigationBar(tabs.map { it.first }, selected, goToTab) },
        ) { padding ->
            // A notification tap opens its document (AppLinks is filled by the platform entry point).
            val linked by app.docvault.data.notify.AppLinks.document.collectAsStateWithLifecycle()
            LaunchedEffect(linked) {
                linked?.let { id ->
                    app.docvault.data.notify.AppLinks.consumed()
                    nav.navigate(ViewerRoute(id))
                }
            }
            Row(Modifier.padding(padding)) {
            if (!fullScreen && rail) AdaptiveNavigationRail(tabs.map { it.first }, selected, goToTab, Modifier.fillMaxHeight())
            // "New documents found" notification: the review list lives in the Library, so go there.
            val importReview by app.docvault.data.notify.AppLinks.importReview.collectAsStateWithLifecycle()
            LaunchedEffect(importReview) {
                if (importReview) nav.navigate(LibraryRoute) {
                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                }
            }
            NavHost(nav, startDestination = LibraryRoute, modifier = Modifier.weight(1f)) {
                composable<LibraryRoute> {
                    DocumentsWithDetail(nav) { open, current ->
                        LibraryScreen(onSearch = { nav.navigate(SearchRoute()) }, onOpen = open, onQueue = { nav.navigate(OfflineQueueRoute) }, onNotes = { nav.navigate(NotesRoute) }, currentId = current)
                    }
                }
                composable<FavouritesRoute> {
                    DocumentsWithDetail(nav) { open, current -> app.docvault.ui.favourites.FavouritesScreen(koinViewModel(), onOpen = open, currentId = current) }
                }
                composable<OfflineQueueRoute> { ReadableWidth {
                    OfflineQueueScreen(koinViewModel(), onBack = { nav.popBackStack() })
                } }
                composable<SearchRoute> { e -> ReadableWidth {
                    // The ViewModel lives in this back-stack entry: back from a result restores query + rows (VIEW-4).
                    val askApi = koinInject<AskApi>()
                    val askScope = rememberCoroutineScope()
                    SearchScreen(
                        koinViewModel<SearchViewModel>(), onOpen = { nav.navigate(it.route()) }, onCancel = { nav.popBackStack() },
                        initialQuery = e.toRoute<SearchRoute>().query,
                        // No detail answers the question: a normal Ask conversation with it.
                        onAsk = { q ->
                            askScope.launch { runCatching { askApi.createConversation(ScopeDto.All) }.onSuccess { conv -> nav.navigate(ConversationRoute(conv.id, q)) } }
                        },
                    )
                } }
                composable<ViewerRoute> { e ->
                    val target = e.toRoute<ViewerRoute>().target()
                    ViewerScreen(
                        koinViewModel<ViewerViewModel>(parameters = { parametersOf(target) }), onBack = { nav.popBackStack() },
                        onSimilar = { id, title -> nav.navigate(SimilarRoute(id, title)) },
                        onSearch = { q -> nav.navigate(SearchRoute(q)) },
                        onOpenDocument = { t -> nav.navigate(t.route()) },
                    )
                }
                composable<CategoriesRoute> {
                    androidx.compose.foundation.layout.Column {
                        Box(Modifier.weight(1f)) {
                            CategoriesScreen(koinViewModel(), onOpen = { nav.navigate(CategoryRoute(it.id)) }, onEdit = { nav.navigate(ManageCategoriesRoute) })
                        }
                        app.docvault.ui.ads.AdSlot()
                    }
                }
                composable<CategoryRoute> { e ->
                    val key = CategoryKey(e.toRoute<CategoryRoute>().categoryId)
                    DocumentsWithDetail(nav) { open, current -> CategoryScreen(koinViewModel(), key, onOpen = open, onBack = { nav.popBackStack() }, currentId = current) }
                }
                composable<ManageCategoriesRoute> { ReadableWidth { ManageCategoriesScreen(koinViewModel(), onDone = { nav.popBackStack() }) } }
                composable<AskRoute> { ReadableWidth {
                    AskHomeScreen(koinViewModel(), onOpenConversation = { nav.navigate(ConversationRoute(it.conversationId, it.question)) }, onSearch = { nav.navigate(SearchRoute()) })
                } }
                composable<ConversationRoute> { e -> ReadableWidth {
                    val route = e.toRoute<ConversationRoute>()
                    val library = koinInject<LibraryStore>()
                    val documents by remember { library.feed() }.collectAsStateWithLifecycle(emptyList())
                    val categories by remember { library.categories() }.collectAsStateWithLifecycle(emptyList())
                    val askApi = koinInject<AskApi>()
                    val koinStart = koinInject<app.docvault.ui.research.StartResearch>()
                    val scope = rememberCoroutineScope()
                    ConversationScreen(
                        koinViewModel<ConversationViewModel>(parameters = { parametersOf(route.conversationId, route.question) }),
                        documents, categories,
                        onOpen = { nav.navigate(it.route()) },
                        // "Ask across all documents instead": a new all-documents conversation with the same question.
                        onAskAll = { q ->
                            scope.launch {
                                runCatching { askApi.createConversation(ScopeDto.All) }.onSuccess { conv ->
                                    nav.navigate(ConversationRoute(conv.id, q)) { popUpTo<ConversationRoute> { inclusive = true } }
                                }
                            }
                        },
                        onBack = { nav.popBackStack() },
                        // RES-1 "Go deeper": a report from the same question and scope.
                        onGoDeeper = { messageId ->
                            scope.launch {
                                koinStart.goDeeper(messageId).onSuccess { nav.navigate(ResearchRoute(it)) }
                            }
                        },
                    )
                } }
                composable<ResearchRoute> { e -> ReadableWidth {
                    val id = e.toRoute<ResearchRoute>().researchId
                    val askApi2 = koinInject<AskApi>()
                    val scope2 = rememberCoroutineScope()
                    app.docvault.ui.research.ResearchScreen(
                        koinViewModel<app.docvault.ui.research.ResearchViewModel>(parameters = { parametersOf(id) }),
                        onBack = { nav.popBackStack() },
                        onOpen = { nav.navigate(it.route()) },
                        // "Quick answer instead": a normal Ask conversation with the same question.
                        onQuickAnswer = { q ->
                            scope2.launch {
                                runCatching { askApi2.createConversation(ScopeDto.All) }.onSuccess { conv -> nav.navigate(ConversationRoute(conv.id, q)) }
                            }
                        },
                    )
                } }
                composable<NotesRoute> { ReadableWidth {
                    app.docvault.ui.research.NotesScreen(koinViewModel(), onBack = { nav.popBackStack() }, onOpen = { nav.navigate(ResearchRoute(it)) })
                } }
                composable<SimilarRoute> { e ->
                    val route = e.toRoute<SimilarRoute>()
                    val library = koinInject<LibraryStore>()
                    val docs by remember { library.feed() }.collectAsStateWithLifecycle(emptyList())
                    val cats by remember { library.categories() }.collectAsStateWithLifecycle(emptyList())
                    val cards = remember(docs, cats) { app.docvault.ui.library.buildCards(docs, emptyList(), emptyMap(), emptyMap(), cats).associateBy { it.id } }
                    app.docvault.ui.research.SimilarScreen(
                        koinViewModel<app.docvault.ui.research.SimilarViewModel>(parameters = { parametersOf(route.documentId) }),
                        route.title, cards, onBack = { nav.popBackStack() }, onOpen = { nav.navigate(it.route()) },
                    )
                }
                composable<ProfileRoute> { ReadableWidth {
                    ProfileScreen(
                        koinViewModel(),
                        onPrivacy = { nav.navigate(PrivacyRoute) },
                        onNotifications = { nav.navigate(NotificationsRoute) },
                        onSignInMethods = { nav.navigate(SignInMethodsRoute) },
                        onFolders = { nav.navigate(FoldersRoute) },
                        onReminders = { nav.navigate(RemindersRoute) },
                    )
                } }
                composable<FoldersRoute> {
                    ReadableWidth {
                        // A new folder: go to the Library, which scans and shows what it found.
                        app.docvault.ui.library.WatchedFoldersScreen(koinViewModel(), onBack = { nav.popBackStack() }, onAdded = { app.docvault.data.notify.AppLinks.openImportReview() })
                    }
                }
                composable<RemindersRoute> { ReadableWidth { app.docvault.ui.viewer.RemindersScreen(koinViewModel(), onBack = { nav.popBackStack() }, onOpen = { nav.navigate(ViewerRoute(it)) }) } }
                composable<NotificationsRoute> { ReadableWidth { app.docvault.ui.profile.NotificationsScreen(koinViewModel(), onBack = { nav.popBackStack() }) } }
                composable<SignInMethodsRoute> { ReadableWidth { app.docvault.ui.profile.SignInMethodsScreen(koinViewModel(), onBack = { nav.popBackStack() }) } }
                composable<PrivacyRoute> { ReadableWidth {
                    PrivacyScreen(
                        koinViewModel(),
                        onBack = { nav.popBackStack() },
                        onExport = { nav.navigate(ExportRoute) },
                        onLinks = { nav.navigate(SharedLinksRoute) },
                        onDeleteAll = { nav.navigate(DeleteAllRoute) },
                    )
                } }
                composable<ExportRoute> { ReadableWidth { ExportScreen(koinViewModel(), onBack = { nav.popBackStack() }) } }
                composable<SharedLinksRoute> { ReadableWidth { SharedLinksScreen(koinViewModel(), onBack = { nav.popBackStack() }) } }
                composable<DeleteAllRoute> { ReadableWidth {
                    DeleteAllScreen(koinViewModel(), onBack = { nav.popBackStack() }, onExport = { nav.navigate(ExportRoute) })
                } }
            }
            }
        }
    }
}

/**
 * A document list that, on large screens, opens documents beside itself (list-detail) instead of
 * full screen. Each open document gets its own ViewModel store, cleared when another is chosen, so
 * switching documents releases the previous one's renderer.
 */
@Composable
private fun DocumentsWithDetail(
    nav: androidx.navigation.NavController,
    list: @Composable (open: (ViewerTarget) -> Unit, currentId: String?) -> Unit,
) {
    var selected by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    app.docvault.ui.adaptive.ListDetail(
        selectedId = selected,
        onCollapseToSingle = { id -> selected = null; nav.navigate(ViewerRoute(id)) },
        list = { twoPane ->
            // The banner (free accounts) sits under the list only, never under an open document.
            androidx.compose.foundation.layout.Column {
                Box(Modifier.weight(1f)) {
                    list(
                        { t -> if (twoPane && t.range == null) selected = t.documentId else nav.navigate(t.route()) },
                        if (twoPane) selected else null,
                    )
                }
                app.docvault.ui.ads.AdSlot()
            }
        },
        detail = { id, width ->
            androidx.compose.runtime.key(id) {
                val owner = remember {
                    object : androidx.lifecycle.ViewModelStoreOwner {
                        override val viewModelStore = androidx.lifecycle.ViewModelStore()
                    }
                }
                androidx.compose.runtime.DisposableEffect(Unit) { onDispose { owner.viewModelStore.clear() } }
                androidx.compose.runtime.CompositionLocalProvider(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides owner) {
                    ViewerScreen(
                        koinViewModel<ViewerViewModel>(parameters = { parametersOf(ViewerTarget(id)) }),
                        onBack = { selected = null },
                        onSimilar = { i, t -> nav.navigate(SimilarRoute(i, t)) },
                        paneWidthDp = width,
                        onSearch = { q -> nav.navigate(SearchRoute(q)) },
                        onOpenDocument = { t -> nav.navigate(t.route()) },
                    )
                }
            }
        },
    )
}
