package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.download.model.Download
import io.kotest.matchers.shouldBe
import mihon.core.common.MangaOrdinal
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

class ChapterListFilterTest {
    private val items = listOf(1L, 3L, 2L, 4L).map { id ->
        ChapterList.Item(
            chapter = Chapter.create().copy(
                id = id,
                number = MangaOrdinal.parse(id.toString()),
                read = id == 3L,
                bookmark = id != 4L,
            ),
            downloadState = if (id == 1L) Download.State.NOT_DOWNLOADED else Download.State.DOWNLOADED,
        )
    }

    private fun visible(flags: Long, downloadedOnly: Boolean = false): List<Long> {
        val manga = Manga.create().copy(source = 42L, chapterFlags = Manga.CHAPTER_SORTING_NUMBER or flags)
        return items.applyChapterFilters(manga, downloadedOnly).map { it.id }.toList()
    }

    @Test
    fun respectsMangaSortDirection() {
        visible(Manga.CHAPTER_SORT_DESC) shouldBe listOf(4L, 3L, 2L, 1L)
        visible(Manga.CHAPTER_SORT_ASC) shouldBe listOf(1L, 2L, 3L, 4L)
    }

    @Test
    fun combinesReadBookmarkAndDownloadFilters() {
        val flags = Manga.CHAPTER_SHOW_UNREAD or Manga.CHAPTER_SHOW_BOOKMARKED
        visible(flags) shouldBe listOf(2L, 1L)
        visible(flags, downloadedOnly = true) shouldBe listOf(2L)
        visible(flags or Manga.CHAPTER_SHOW_NOT_DOWNLOADED) shouldBe listOf(1L)
        visible(Manga.CHAPTER_SHOW_READ or Manga.CHAPTER_SHOW_NOT_BOOKMARKED) shouldBe emptyList<Long>()
    }
}
