package mihon.domain.discover.interactor

import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runs a few lookups at a time so the catalogue isn't flooded. Some may fail, but not so many that the picks would be
 * made from half of the library.
 */
class CatalogueLookups(
    private val onProgress: (done: Int, total: Int) -> Unit,
) {
    private val semaphore = Semaphore(5)
    private val done = AtomicInteger()
    private val total = AtomicInteger()
    private val failed = AtomicInteger()

    @Volatile
    var hadFailures = false
        private set

    /** @param isOptional whether the picks can do without all of them, such as when one tracker is down */
    suspend fun <T, R> map(
        items: List<T>,
        isOptional: Boolean = false,
        lookup: suspend (T) -> R,
    ): List<R?> = coroutineScope {
        onProgress(done.get(), total.addAndGet(items.size))
        items.map { item ->
            async {
                semaphore.withPermit {
                    val result = try {
                        lookup(item)
                    } catch (e: IOException) {
                        recordFailure(e, isOptional)
                        null
                    } catch (e: HttpException) {
                        recordFailure(e, isOptional)
                        null
                    }
                    onProgress(done.incrementAndGet(), total.get())
                    result
                }
            }
        }
            .awaitAll()
    }

    private fun recordFailure(e: Exception, isOptional: Boolean) {
        hadFailures = true
        logcat(LogPriority.WARN, e) { "A catalogue lookup failed" }
        if (!isOptional && failed.incrementAndGet() > MAX_FAILED) throw e
    }

    companion object {
        private const val MAX_FAILED = 5
    }
}
