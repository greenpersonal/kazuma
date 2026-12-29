package tachiyomi.domain.library.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SortTagOrderTest {
    @Test
    fun `Komikku indexed tags retain their order and special characters`() {
        val stored = setOf("10|Drama", "0|Action", "2|A|B", "invalid", "bad|Comedy")
        SortTagOrder.decode(stored) shouldBe listOf("Action", "A|B", "Drama")
        SortTagOrder.decode(SortTagOrder.encode(listOf("Drama", "Action"))) shouldBe listOf("Drama", "Action")
    }

    @Test
    fun `first matching priority determines rank like Komikku`() {
        val priorities = listOf("Action", "Drama", "Comedy")
        SortTagOrder.rank(listOf("Comedy", "Action"), priorities) shouldBe 0
        SortTagOrder.rank(listOf("Drama"), priorities) shouldBe 1
        SortTagOrder.rank(listOf("Romance"), priorities) shouldBe -1
    }

    @Test
    fun `Komikku sort name is compatible in both directions`() {
        val sort = LibrarySort(LibrarySort.Type.Tags, LibrarySort.Direction.Ascending)
        sort.serialize() shouldBe "TAG_LIST,ASCENDING"
        LibrarySort.deserialize("TAG_LIST,ASCENDING") shouldBe sort
        LibrarySort.deserialize("TAGS,ASCENDING") shouldBe sort
    }
}
