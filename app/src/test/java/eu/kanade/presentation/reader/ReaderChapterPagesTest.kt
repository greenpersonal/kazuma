package eu.kanade.presentation.reader

import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ReaderChapterPagesTest {
    private fun chapter(read: Boolean) = ReaderChapter(Chapter.create().copy(read = read, lastPageRead = 3)).apply {
        state = ReaderChapter.State.Loaded(List(5) { ReaderPage(it) })
    }

    @Test
    fun selectedPageOverridesSavedPositionAndReadStatus() {
        for (read in listOf(true, false)) {
            val target = chapter(read)
            target.jumpIndex(1) shouldBe 1
            target.jumpIndex(0) shouldBe 0
            target.jumpIndex(9) shouldBe 4
            target.chapter.lastPageRead shouldBe 3
        }
    }

    @Test
    fun chapterTapStillResumesUnreadChaptersOnly() {
        chapter(true).jumpIndex(-1) shouldBe 0
        chapter(false).jumpIndex(-1) shouldBe 3
    }

    @Test
    fun scrollingUpAnchorsOnLastPageAfterHeaderAndOptionalLoader() {
        previousChapterAnchor(position = 0, count = 1) shouldBe 1
        previousChapterAnchor(position = 0, count = 23) shouldBe 23
        previousChapterAnchor(position = 2, count = 23) shouldBe 24
    }
}
