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
    Box(Modifier) {
        val nav = rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val selected = tabs.indexOfFirst { (_, route) -> entry?.destination?.hasRoute(route::class) == true }
            .coerceAtLeast(0)
        Scaffold(
            containerColor = DocVaultTheme.colors.bgCanvas,
            bottomBar = {
                AdaptiveNavigationBar(tabs.map { it.first }, selected) { index ->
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
                composable<LibraryRoute> { LibraryScreen() }
                composable<CategoriesRoute> {
                    PlaceholderScreen("Categories", DvIcons.Categories, "Organise documents into categories.")
                }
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
