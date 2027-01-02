package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.io.IOException

class ReadingOrderTest {

    private fun chapter(pageCount: Int): ReaderChapter {
        val chapter = mockk<ReaderChapter>()
        val pages = List(pageCount) { index ->
            ReaderPage(index).also {
                it.chapter = chapter
                it.status = Page.State.Ready
            }
        }
        every { chapter.pages } returns pages
        return chapter
    }

    private val previous = chapter(3)
    private val current = chapter(10)
    private val next = chapter(4)

    private val chapters = ViewerChapters(current, previous, next)

    private val ReaderChapter.list get() = pages.orEmpty()

    @Test
    fun `the page being read comes first, then those ahead, then those behind`() {
        val order = current.list.sortedBy { chapters.readingOrder(it, current.list[4]) }.map { it.index }
        order shouldBe listOf(4, 5, 6, 7, 8, 9, 3, 2, 1, 0)
    }

    @Test
    fun `continues into the chapters around`() {
        val atEnd = (current.list + next.list).sortedBy { chapters.readingOrder(it, current.list[9]) }
        atEnd.take(4) shouldBe listOf(current.list[9], next.list[0], next.list[1], next.list[2])

        val atStart = (current.list + previous.list).sortedBy { chapters.readingOrder(it, current.list[0]) }
        atStart.drop(9) shouldBe listOf(current.list[9], previous.list[2], previous.list[1], previous.list[0])
    }

    @Test
    fun `enhances the pages ahead, and stops for passed ones but not the one turned to`() = runTest {
        val started = mutableListOf<Int>()
        val stopped = mutableListOf<Int>()
        val ahead = EnhanceAhead(backgroundScope, count = 2) { page ->
            started += page.index
            try {
                awaitCancellation()
            } finally {
                stopped += page.index
            }
        }
        ahead.onPageSelected(current.list[3])
        runCurrent()
        started shouldBe listOf(4, 5)

        ahead.onPageSelected(current.list[4])
        runCurrent()
        started shouldBe listOf(4, 5, 6)
        stopped shouldBe emptyList()

        ahead.onPageSelected(current.list[5])
        runCurrent()
        stopped shouldBe listOf(4)
    }

    @Test
    fun `waits for pages to download`() = runTest {
        val enhanced = mutableListOf<Int>()
        current.list[1].status = Page.State.Queue
        EnhanceAhead(backgroundScope, count = 2) { enhanced += it.index }.onPageSelected(current.list[0])
        runCurrent()
        enhanced shouldBe listOf(2)

        current.list[1].status = Page.State.Ready
        runCurrent()
        enhanced shouldBe listOf(2, 1)
    }

    @Test
    fun `a page that can't be read doesn't stop the others`() = runTest {
        val enhanced = mutableListOf<Int>()
        EnhanceAhead(this, count = 3) { page ->
            if (page.index == 1) throw IOException("No such file")
            if (page.index == 2) throw OutOfMemoryError()
            enhanced += page.index
        }.onPageSelected(current.list[0])
        runCurrent()
        enhanced shouldBe listOf(3)
    }
}
