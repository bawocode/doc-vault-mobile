package app.docvault.ui.favourites

import app.docvault.ui.adaptive.CARD_MIN_WIDTH
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.docvault.data.documents.LibraryController
import app.docvault.data.documents.LibraryStore
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.library.CardActions
import app.docvault.ui.library.CardModel
import app.docvault.ui.library.DocumentCard
import app.docvault.ui.library.buildCards
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.theme.tabular
import app.docvault.ui.viewer.ViewerTarget
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Favourites tab: documents you starred, most recently starred first. Works offline. */
class FavouritesViewModel(store: LibraryStore, private val controller: LibraryController) : ViewModel() {
    val cards: StateFlow<List<CardModel>?> = combine(store.feed(), store.categories()) { docs, cats ->
        val favs = docs.filter { it.favouritedAt != null && it.status != "deleting" }.sortedByDescending { it.favouritedAt }
        buildCards(favs, emptyList(), emptyMap(), emptyMap(), cats)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setFavourite(id: String, favourite: Boolean) = viewModelScope.launch { controller.setFavourite(id, favourite) }
}

@Composable
fun FavouritesScreen(vm: FavouritesViewModel, onOpen: (ViewerTarget) -> Unit, currentId: String? = null) {
    val cards by vm.cards.collectAsStateWithLifecycle()
    val c = DocVaultTheme.colors
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var shareOf by remember { mutableStateOf<CardModel?>(null) }
    shareOf?.let { card -> app.docvault.ui.profile.ShareLinkDialog(card.id, card.title, onDismiss = { shareOf = null }) }
    val actions = CardActions(
        onOpen = { if (it is CardModel.Ready) onOpen(ViewerTarget(it.id)) },
        onShare = { shareOf = it },
        onReview = { onOpen(ViewerTarget(it.id)) }, // the viewer has the categorise sheet
        onFavourite = { card, fav ->
            vm.setFavourite(card.id, fav)
            if (!fav) scope.launch {
                val r = snackbar.showSnackbar("Removed \"${card.title}\" from favourites", actionLabel = "Undo", duration = SnackbarDuration.Long)
                if (r == SnackbarResult.ActionPerformed) vm.setFavourite(card.id, true)
            }
        },
    )
    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(start = DvSpace.pageInset, end = DvSpace.pageInset, top = DvSpace.s5, bottom = DvSpace.s2)) {
                Text("Favourites", style = DocVaultTheme.type.display, color = c.textPrimary, modifier = Modifier.semantics { heading() })
                cards?.let { list ->
                    if (list.isNotEmpty()) Text(if (list.size == 1) "1 document" else "${list.size} documents", style = DocVaultTheme.type.meta.tabular(), color = c.textSecondary)
                }
            }
            val list = cards
            when {
                list == null -> Unit
                list.isEmpty() -> EmptyFavourites()
                else -> LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Adaptive(CARD_MIN_WIDTH),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = DvSpace.pageInset, end = DvSpace.pageInset, top = DvSpace.s2, bottom = DvSpace.s7),
                    verticalItemSpacing = DvSpace.stackGap,
                    horizontalArrangement = Arrangement.spacedBy(DvSpace.stackGap),
                ) {
                    items(list, key = { it.id }) { card -> DocumentCard(card, actions, selected = card.id == currentId) }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = DvSpace.s4))
    }
}

@Composable
private fun EmptyFavourites() {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxSize().padding(DvSpace.pageInset),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp).background(c.warningTint.background, RoundedCornerShape(DvRadius.md)), contentAlignment = Alignment.Center) {
            Icon(DvIcons.Star, contentDescription = null, tint = c.warningTint.content)
        }
        Text("No favourites yet", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s4))
        Text(
            "Tap the star in a document, or press and hold a card in your Library and choose Add to favourites.",
            style = DocVaultTheme.type.bodySmall, color = c.textBody, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = DvSpace.s2),
        )
    }
}
