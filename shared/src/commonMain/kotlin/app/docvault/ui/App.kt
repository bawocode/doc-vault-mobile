package app.docvault.ui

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
import app.docvault.ui.screens.SignOutRow
import org.koin.compose.koinInject
import app.docvault.ui.components.AdaptiveNavigationBar
import app.docvault.ui.components.NavItem
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.screens.DiagnosticsRow
import app.docvault.ui.screens.PlaceholderScreen
import app.docvault.ui.theme.DocVaultTheme
import kotlinx.serialization.Serializable

// Four fixed destinations (ARCH p.8, BRIEF "do not change"). Type-safe routes.
@Serializable data object LibraryRoute
@Serializable data object CategoriesRoute
@Serializable data object AskRoute
@Serializable data object ProfileRoute
@Serializable data object SearchRoute
@Serializable data class CategoryRoute(val categoryId: String? = null)
@Serializable data object ManageCategoriesRoute
/** Viewer target as nav arguments; `start`/`end` < 0 = no highlight. */
@Serializable data class ViewerRoute(
    val documentId: String,
    val page: Int = 1,
    val start: Int = -1,
    val end: Int = -1,
    val fromSearch: Boolean = false,
    val heading: String? = null,
) {
    fun target() = ViewerTarget(
        documentId, page, if (start >= 0 && end > start) start until end else null,
        if (fromSearch) ViewerTarget.Origin.Search else ViewerTarget.Origin.Library, heading,
    )
}

fun ViewerTarget.route() = ViewerRoute(
    documentId, page, range?.first ?: -1, range?.let { it.last + 1 } ?: -1, origin == ViewerTarget.Origin.Search, heading,
)

private val tabs = listOf(
    NavItem("Library", DvIcons.Library, DvIcons.LibraryFilled) to LibraryRoute,
    NavItem("Categories", DvIcons.Categories, DvIcons.CategoriesFilled) to CategoriesRoute,
    NavItem("Ask", DvIcons.Ask, DvIcons.AskFilled) to AskRoute,
    NavItem("Profile", DvIcons.Profile, DvIcons.ProfileFilled) to ProfileRoute,
)

@Composable
fun App() {
    DocVaultTheme {
        val auth = koinInject<AuthRepository>()
        val state by auth.state.collectAsStateWithLifecycle()
        when (state) {
            AuthState.SignedOut -> AuthFlow()
            is AuthState.SignedIn -> MainShell()
        }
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
        val selected = if (dest?.hasRoute(CategoryRoute::class) == true || dest?.hasRoute(ManageCategoriesRoute::class) == true) 1
        else tabs.indexOfFirst { (_, route) -> dest?.hasRoute(route::class) == true }.coerceAtLeast(0)
        // Search and the viewer are full-screen tasks: no tab bar (SCR-p13, p22).
        val fullScreen = entry?.destination?.let { it.hasRoute(SearchRoute::class) || it.hasRoute(ViewerRoute::class) } == true
        Scaffold(
            containerColor = DocVaultTheme.colors.bgCanvas,
            bottomBar = {
                if (!fullScreen) AdaptiveNavigationBar(tabs.map { it.first }, selected) { index ->
                    nav.navigate(tabs[index].second) {
                        // Standard tab behaviour: one copy per tab, state restored on return.
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            },
        ) { padding ->
            NavHost(nav, startDestination = LibraryRoute, modifier = Modifier.padding(padding)) {
                composable<LibraryRoute> {
                    LibraryScreen(onSearch = { nav.navigate(SearchRoute) }, onOpen = { nav.navigate(it.route()) })
                }
                composable<SearchRoute> {
                    // The ViewModel lives in this back-stack entry: back from a result restores query + rows (VIEW-4).
                    SearchScreen(koinViewModel<SearchViewModel>(), onOpen = { nav.navigate(it.route()) }, onCancel = { nav.popBackStack() })
                }
                composable<ViewerRoute> { e ->
                    val target = e.toRoute<ViewerRoute>().target()
                    ViewerScreen(koinViewModel<ViewerViewModel>(parameters = { parametersOf(target) }), onBack = { nav.popBackStack() })
                }
                composable<CategoriesRoute> {
                    CategoriesScreen(koinViewModel(), onOpen = { nav.navigate(CategoryRoute(it.id)) }, onEdit = { nav.navigate(ManageCategoriesRoute) })
                }
                composable<CategoryRoute> { e ->
                    CategoryScreen(koinViewModel(), CategoryKey(e.toRoute<CategoryRoute>().categoryId), onOpen = { nav.navigate(it.route()) }, onBack = { nav.popBackStack() })
                }
                composable<ManageCategoriesRoute> { ManageCategoriesScreen(koinViewModel(), onDone = { nav.popBackStack() }) }
                composable<AskRoute> {
                    PlaceholderScreen("Ask", DvIcons.Ask, "Ask questions about your documents.")
                }
                composable<ProfileRoute> {
                    PlaceholderScreen("Profile", DvIcons.Profile, "Your account and privacy settings.") {
                        DiagnosticsRow()
                        SignOutRow()
                    }
                }
            }
        }
    }
}
