package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * How soon [page] is needed by someone reading [current]: that page first, then the next ones, each before the one as
 * far behind.
 */
fun ViewerChapters.readingOrder(page: ReaderPage, current: ReaderPage?): Int {
    if (current == null) return 0
    val distance = when (page.chapter) {
        current.chapter -> page.index - current.index
        nextChapter -> current.chapter.pages.orEmpty().size - current.index + page.index
        prevChapter -> page.index - page.chapter.pages.orEmpty().size - current.index
        else -> return Int.MAX_VALUE
    }
    return if (distance > 0) distance * 2 - 1 else distance * -2
}

/**
 * Runs [enhance] for the [count] pages after the selected one, once each is ready, and cancels it for those the reader
 * has passed.
 */
class EnhanceAhead(
    private val scope: CoroutineScope,
    private val count: Int,
    private val enhance: suspend (ReaderPage) -> Unit,
) {

    private val jobs = HashMap<ReaderPage, Job>()

    fun onPageSelected(page: ReaderPage) {
        val wanted = page.chapter.pages.orEmpty().drop(page.index).take(count + 1)
        (jobs.keys - wanted.toSet()).forEach { jobs.remove(it)?.cancel() }
        wanted.filterNot { it in jobs }.forEach { jobs[it] = scope.launch { enhanceOnceReady(it) } }
    }

    fun cancel() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }

    private suspend fun enhanceOnceReady(page: ReaderPage) {
        val _ = page.statusFlow.first { it == Page.State.Ready }
        enhance(page)
    }
}
