package eu.kanade.tachiyomi.ui.widget

import android.content.Context
import androidx.core.content.edit
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga

internal enum class ShelfSort { LAST_READ, TITLE, UNREAD }

internal data class Shelf(
    // Null includes future categories too. An empty selection must never expose the entire library.
    val categories: Set<Long>? = null,
    val order: ShelfSort = ShelfSort.LAST_READ,
    val titles: Boolean = true,
    val badges: Boolean = true,
    val page: Int = 0,
) {
    fun entries(library: List<LibraryManga>): List<LibraryManga> {
        val byTitle = compareBy<LibraryManga, String>(String.CASE_INSENSITIVE_ORDER) { it.manga.title }
            .thenBy { it.id }
        val comparator = when (order) {
            ShelfSort.LAST_READ -> compareByDescending<LibraryManga> { it.lastRead }.then(byTitle)
            ShelfSort.UNREAD -> compareByDescending<LibraryManga> { it.unreadCount }.then(byTitle)
            ShelfSort.TITLE -> byTitle
        }
        return library.asSequence().filter { book ->
            categories == null || book.categories.any { it in categories } ||
                (book.categories.isEmpty() && Category.UNCATEGORIZED_ID in categories)
        }.distinctBy { it.id }.sortedWith(comparator).toList()
    }

    fun save(context: Context, id: Int) {
        context.shelfPreferences(id).edit {
            putStringSet("categories", categories?.map { it.toString() }?.toSet())
            putString("order", order.name)
            putBoolean("titles", titles)
            putBoolean("badges", badges)
            putInt("page", page)
        }
    }
}

internal fun Context.shelfPreferences(id: Int) = getSharedPreferences("library_widget_$id", Context.MODE_PRIVATE)

internal fun Context.shelf(id: Int): Shelf? = with(shelfPreferences(id)) {
    if (!contains("order")) return null
    Shelf(
        categories = getStringSet("categories", null)?.mapNotNull { it.toLongOrNull() }?.toSet(),
        order = ShelfSort.entries.firstOrNull { it.name == getString("order", null) } ?: ShelfSort.LAST_READ,
        titles = getBoolean("titles", true),
        badges = getBoolean("badges", true),
        page = getInt("page", 0),
    )
}
