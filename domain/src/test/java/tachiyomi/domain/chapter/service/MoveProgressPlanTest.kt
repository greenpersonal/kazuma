package tachiyomi.domain.chapter.service

import io.kotest.matchers.shouldBe
import mihon.core.common.MangaOrdinal
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class MoveProgressPlanTest {
    private fun chapter(id: Long, number: String, sourceOrder: Long = id) =
        Chapter.create().copy(id = id, number = MangaOrdinal.parse(number), sourceOrder = sourceOrder)

    @Test
    fun `selected chapter and later chapters become unread`() {
        val chapters = listOf(
            chapter(3, "3").copy(read = true),
            chapter(1, "1"),
            chapter(2, "2").copy(read = true),
            chapter(4, "4"),
        )
        val plan = MoveProgressPlan.create(chapters, 2)!!
        plan.read.map { it.id } shouldBe listOf(1L)
        plan.unread.map { it.id } shouldBe listOf(3L, 2L, 4L)
        plan.trackerProgress shouldBe 1.0
    }

    @Test
    fun `first chapter resets tracker progress`() {
        MoveProgressPlan.create(listOf(chapter(1, "1")), 1)?.trackerProgress shouldBe 0.0
    }

    @Test
    fun `unnumbered chapters use source order and avoid guessing tracker progress`() {
        val chapters = listOf(chapter(1, "nan", 2), chapter(2, "2", 1), chapter(3, "3", 0))
        val plan = MoveProgressPlan.create(chapters, 2)!!
        plan.read.map { it.id } shouldBe listOf(1L)
        plan.unread.map { it.id } shouldBe listOf(2L, 3L)
        plan.trackerProgress shouldBe null
    }

    @Test
    fun `duplicate chapter numbers share the boundary`() {
        val plan = MoveProgressPlan.create(listOf(chapter(1, "1"), chapter(2, "2"), chapter(3, "2")), 2)!!
        plan.read.map { it.id } shouldBe listOf(1L)
        plan.unread.map { it.id } shouldBe listOf(2L, 3L)
    }
}
