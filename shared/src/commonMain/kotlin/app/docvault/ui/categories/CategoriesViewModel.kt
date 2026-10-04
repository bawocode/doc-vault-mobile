package app.docvault.ui.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.LibraryController
import app.docvault.data.documents.LibraryStore
import app.docvault.ui.library.orderedTree
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A category tile (SCR-p35): counts come from the documents on this phone, so they're right offline. */
data class CategoryTile(val category: CategoryDto, val depth: Int, val documentCount: Int, val childNames: List<String>)

data class CategoriesState(
    val tiles: List<CategoryTile> = emptyList(),
    val documentCount: Int = 0,
    val uncategorised: Int = 0,
    val documents: List<DocumentDto> = emptyList(),
)

class CategoriesViewModel(private val store: LibraryStore, private val controller: LibraryController) : ViewModel() {
    val state: StateFlow<CategoriesState> = combine(store.categories(), store.feed()) { cats, docs ->
        val visible = docs.filter { it.status != "deleting" }
        val counts = HashMap<String, Int>()
        visible.forEach { d -> d.categoryIds.forEach { counts[it] = (counts[it] ?: 0) + 1 } }
        val children = cats.groupBy { it.parentId }
        CategoriesState(
            tiles = orderedTree(cats).map { (cat, depth) ->
                CategoryTile(cat, depth, counts[cat.id] ?: 0, (children[cat.id] ?: emptyList()).map { it.name })
            },
            documentCount = visible.size,
            uncategorised = visible.count { it.categoryIds.isEmpty() },
            documents = visible,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesState())

    val messages = controller.messages

    fun create(name: String, colorKey: String, parentId: String? = null) = viewModelScope.launch { controller.createCategory(name, colorKey, parentId) }
    fun rename(id: String, name: String) = viewModelScope.launch { controller.renameCategory(id, name) }
    fun nest(id: String, parentId: String?) = viewModelScope.launch { controller.moveCategory(id, parentId) }
    fun merge(id: String, into: String) = viewModelScope.launch { controller.mergeCategory(id, into) }
    fun delete(id: String) = viewModelScope.launch { controller.deleteCategory(id) }

    /** Move one tile up or down among its siblings (the arrows; SCR-p36). */
    fun move(id: String, delta: Int) {
        val tiles = state.value.tiles
        val me = tiles.firstOrNull { it.category.id == id } ?: return
        val siblings = tiles.filter { it.category.parentId == me.category.parentId }.map { it.category.id }.toMutableList()
        val i = siblings.indexOf(id)
        val j = i + delta
        if (j !in siblings.indices) return
        siblings.removeAt(i)
        siblings.add(j, id)
        viewModelScope.launch { controller.orderCategories(siblings) }
    }

    fun addTo(categoryId: String, documentId: String) = viewModelScope.launch {
        val doc = store.document(documentId) ?: return@launch
        controller.setCategories(documentId, (doc.categoryIds + categoryId).distinct())
    }

    fun setCategories(documentId: String, ids: List<String>) = viewModelScope.launch { controller.setCategories(documentId, ids) }
}
