package eu.kanade.tachiyomi.ui.widget

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.Manga
import kotlin.time.Instant

class ShelfTest {
    private val first = LibraryManga(
        Manga.create().copy(id = 1, title = "Aria"),
        listOf(1L, 2L),
        12,
        11,
        0,
        null,
        null,
        Instant.fromEpochMilliseconds(1000),
    )
    private val second = first.copy(
        manga = first.manga.copy(id = 2, title = "Bleach"),
        categories = listOf(2L),
        readCount = 2,
        lastRead = null,
    )
    private val third = first.copy(
        manga = first.manga.copy(id = 3, title = "Claymore"),
        categories = emptyList(),
        lastRead = Instant.fromEpochMilliseconds(2000),
    )
    private val books = listOf(second, third, first)

    @Test
    fun selectedCategoriesAreAUnion() {
        Shelf(setOf(1L, 2L)).entries(books + first) shouldBe listOf(first, second)
        Shelf(setOf(1L)).entries(books) shouldBe listOf(first)
        Shelf(setOf(0L)).entries(books) shouldBe listOf(third)
        Shelf(setOf(99L)).entries(books) shouldBe emptyList()
        Shelf(emptySet()).entries(books) shouldBe emptyList()
    }

    @Test
    fun sortingIsStableAcrossPages() {
        Shelf().entries(books) shouldBe listOf(third, first, second)
        Shelf(order = ShelfSort.TITLE).entries(books) shouldBe listOf(first, second, third)
        Shelf(order = ShelfSort.UNREAD).entries(books) shouldBe listOf(second, first, third)
    }
}
