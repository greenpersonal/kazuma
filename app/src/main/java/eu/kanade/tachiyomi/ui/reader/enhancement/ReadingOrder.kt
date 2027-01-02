package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat

/**
 * How soon [page] is needed by someone reading [current]: that page first, then the next ones, then those behind.
 */
fun ViewerChapters.readingOrder(page: ReaderPage, current: ReaderPage?): Int {
    if (current == null) return 0
    val distance = when (page.chapter) {
        current.chapter -> page.index - current.index
        nextChapter -> current.chapter.pages.orEmpty().size - current.index + page.index
        prevChapter -> page.index - page.chapter.pages.orEmpty().size - current.index
        else -> return Int.MAX_VALUE
    }
    return if (distance >= 0) distance else BEHIND - distance
}

/**
 * Runs [enhance] for the [count] pages after the selected one, once each is ready, and cancels it for those the reader
 * has passed. The selected page is left to the view showing it, but one already being worked on goes on.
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
        wanted.drop(1).filterNot { it in jobs }.forEach { jobs[it] = scope.launch { enhanceOnceReady(it) } }
    }

    fun cancel() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }

    private suspend fun enhanceOnceReady(page: ReaderPage) {
        val _ = page.statusFlow.first { it == Page.State.Ready }
        try {
            enhance(page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The view showing the page tells the reader, if they get to it
            logcat(LogPriority.WARN, e) { "Couldn't enhance page ${page.number} ahead" }
        } catch (e: OutOfMemoryError) {
            logcat(LogPriority.WARN, e) { "No memory to enhance page ${page.number} ahead" }
        }
    }
}

// More than the pages loaded ahead
private const val BEHIND = 1000
